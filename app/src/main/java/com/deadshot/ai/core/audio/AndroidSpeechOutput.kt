package com.deadshot.ai.core.audio

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.Closeable
import java.util.Locale
import java.util.UUID

enum class SpeechOutputState { IDLE, SPEAKING, UNAVAILABLE, ERROR }

data class OfflineVoiceDescriptor(
    val name: String,
    val languageTag: String,
    val quality: Int,
    val latency: Int
)

data class SpeechPlaybackResult(
    val started: Boolean,
    val voiceName: String? = null,
    val languageTag: String,
    val reason: String? = null
)

enum class PersonalAgentVoiceAssignmentStatus {
    NOT_CONFIGURED,
    READY,
    ENGINE_CHANGED,
    VOICE_MISSING,
    CONFLICT
}

data class PersonalAgentVoiceAssignment(
    val characterId: String,
    val voiceName: String?,
    val status: PersonalAgentVoiceAssignmentStatus,
    val reason: String? = null
)

/** Android platform TTS output that selects installed offline voices only. */
class AndroidSpeechOutput(
    context: Context,
    private val onState: (SpeechOutputState) -> Unit = {}
) : Closeable {
    private val appContext = context.applicationContext
    private val initResult = CompletableDeferred<Int>()
    private val playbackMutex = Mutex()
    private val tts = TextToSpeech(appContext) { status ->
        if (!initResult.isCompleted) initResult.complete(status)
    }
    @Volatile private var closed = false

    suspend fun availableOfflineVoices(languageTag: String): List<OfflineVoiceDescriptor> =
        withContext(Dispatchers.Main.immediate) {
            if (closed || withTimeout(INIT_TIMEOUT_MS) { initResult.await() } != TextToSpeech.SUCCESS) {
                return@withContext emptyList()
            }
            val language = Locale.forLanguageTag(languageTag)
            if (language.language.isBlank() || language.language == "und") return@withContext emptyList()
            tts.voices.orEmpty()
                .filter { !it.isNetworkConnectionRequired && it.locale.language.equals(language.language, true) }
                .sortedWith(compareByDescending<Voice> { it.quality }.thenBy { it.latency }.thenBy { it.name })
                .map { OfflineVoiceDescriptor(it.name, it.locale.toLanguageTag(), it.quality, it.latency) }
        }

    /**
     * Returns the persisted offline Bengali voice lock for each Personal Agent.
     * A lock is READY only when the current TTS engine still exposes it and no
     * other Personal Agent uses the same installed voice identity.
     */
    suspend fun personalAgentVoiceAssignments(
        languageTag: String = "bn-BD",
        additionalCharacterIds: List<String> = emptyList()
    ): List<PersonalAgentVoiceAssignment> = withContext(Dispatchers.Main.immediate) {
        val ids = (PersonalAgentVoiceAssignmentPolicy.characterIds + additionalCharacterIds)
            .filter(PersonalAgentVoiceAssignmentPolicy::isPersonalAgent).distinct()
        if (closed || withTimeout(INIT_TIMEOUT_MS) { initResult.await() } != TextToSpeech.SUCCESS) {
            return@withContext ids.map {
                PersonalAgentVoiceAssignment(
                    it, null, PersonalAgentVoiceAssignmentStatus.NOT_CONFIGURED,
                    "Android Text-to-Speech is unavailable."
                )
            }
        }
        val locale = Locale.forLanguageTag(languageTag)
        if (locale.language != "bn") {
            return@withContext ids.map {
                PersonalAgentVoiceAssignment(
                    it, null, PersonalAgentVoiceAssignmentStatus.NOT_CONFIGURED,
                    "Personal Agent voice setup currently requires Bengali (bn-BD)."
                )
            }
        }
        val installedNames = tts.voices.orEmpty()
            .filter { !it.isNetworkConnectionRequired && it.locale.language.equals(locale.language, true) }
            .map { it.name }
            .toSet()
        val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val engine = tts.defaultEngine.orEmpty()
        ids.map { characterId ->
            val voiceName = prefs.getString(characterId + ".voice", null)
            val status = when {
                voiceName.isNullOrBlank() -> PersonalAgentVoiceAssignmentStatus.NOT_CONFIGURED
                prefs.getString(characterId + ".engine", "") != engine ||
                    !prefs.getString(characterId + ".locale", "").equals(locale.toLanguageTag(), true) ->
                    PersonalAgentVoiceAssignmentStatus.ENGINE_CHANGED
                voiceName !in installedNames -> PersonalAgentVoiceAssignmentStatus.VOICE_MISSING
                ids.any { otherId ->
                    otherId != characterId && prefs.getString(otherId + ".voice", null) == voiceName
                } -> PersonalAgentVoiceAssignmentStatus.CONFLICT
                else -> PersonalAgentVoiceAssignmentStatus.READY
            }
            PersonalAgentVoiceAssignment(
                characterId = characterId,
                voiceName = voiceName,
                status = status,
                reason = when (status) {
                    PersonalAgentVoiceAssignmentStatus.NOT_CONFIGURED -> "No voice has been selected."
                    PersonalAgentVoiceAssignmentStatus.READY -> null
                    PersonalAgentVoiceAssignmentStatus.ENGINE_CHANGED -> "The active TTS engine or language changed; select and save a voice again."
                    PersonalAgentVoiceAssignmentStatus.VOICE_MISSING -> "The locked offline voice is no longer installed."
                    PersonalAgentVoiceAssignmentStatus.CONFLICT -> "This voice identity is also assigned to another Personal Agent."
                }
            )
        }
    }

    /**
     * Saves one installed offline Bengali voice for one Personal Agent.
     * The same Android voice name can never be assigned to two Personal Agents.
     * Gender/timbre is not inferred from Android voice metadata; the owner must audition it.
     */
    suspend fun assignPersonalAgentVoice(
        characterId: String,
        voiceName: String,
        languageTag: String = "bn-BD"
    ) = playbackMutex.withLock {
        require(PersonalAgentVoiceAssignmentPolicy.isPersonalAgent(characterId)) {
            "Only the six registered Personal Agent voice identities can be configured here."
        }
        require(voiceName.isNotBlank()) { "Select an installed offline voice first." }
        withContext(Dispatchers.Main.immediate) {
            check(!closed && withTimeout(INIT_TIMEOUT_MS) { initResult.await() } == TextToSpeech.SUCCESS) {
                "Android Text-to-Speech is unavailable."
            }
            val locale = Locale.forLanguageTag(languageTag)
            require(locale.language == "bn") { "Personal Agent voices must use Bengali (bn-BD)." }
            val compatible = tts.voices.orEmpty().firstOrNull {
                it.name == voiceName &&
                    !it.isNetworkConnectionRequired &&
                    it.locale.language.equals(locale.language, true)
            }
            requireNotNull(compatible) {
                "The selected voice is not an installed offline Bengali voice on this device."
            }
            check(tts.setVoice(compatible) == TextToSpeech.SUCCESS) {
                "The active Android TTS engine rejected this offline voice."
            }
            val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val currentAssignments = PersonalAgentVoiceAssignmentPolicy.characterIds.mapNotNull { id ->
                prefs.getString(id + ".voice", null)?.let { id to it }
            }.toMap()
            require(
                PersonalAgentVoiceAssignmentPolicy.canAssign(characterId, voiceName, currentAssignments)
            ) {
                "That offline voice is already locked to another Personal Agent. Choose a different voice."
            }
            val saved = prefs.edit()
                .putString(characterId + ".voice", compatible.name)
                .putString(characterId + ".engine", tts.defaultEngine.orEmpty())
                .putString(characterId + ".locale", locale.toLanguageTag())
                .commit()
            check(saved) { "Could not persist the Personal Agent voice assignment." }
        }
    }

    suspend fun speak(
        text: String,
        languageTag: String = "bn-BD",
        characterId: String = "normal",
        onPlaybackStarted: (() -> Unit)? = null
    ): SpeechPlaybackResult = playbackMutex.withLock {
        val normalized = text.trim()
        if (normalized.isBlank()) {
            return@withLock SpeechPlaybackResult(false, languageTag = languageTag, reason = "Speech text is empty.")
        }
        if (normalized.length > MAX_SPEECH_CHARS) {
            return@withLock SpeechPlaybackResult(false, languageTag = languageTag, reason = "Speech text exceeds the safe limit.")
        }
        if (!characterId.matches(Regex("[a-z][a-z0-9._-]{1,48}"))) {
            return@withLock SpeechPlaybackResult(false, languageTag = languageTag, reason = "Invalid character voice profile.")
        }
        val initStatus = try {
            withTimeout(INIT_TIMEOUT_MS) { initResult.await() }
        } catch (_: Exception) {
            onState(SpeechOutputState.UNAVAILABLE)
            return@withLock SpeechPlaybackResult(false, languageTag = languageTag, reason = "Android TTS did not initialize.")
        }
        if (closed || initStatus != TextToSpeech.SUCCESS) {
            onState(SpeechOutputState.UNAVAILABLE)
            return@withLock SpeechPlaybackResult(false, languageTag = languageTag, reason = "Android TTS is unavailable.")
        }

        val locale = Locale.forLanguageTag(languageTag)
        if (locale.language.isBlank() || locale.language == "und") {
            onState(SpeechOutputState.ERROR)
            return@withLock SpeechPlaybackResult(false, languageTag = languageTag, reason = "Invalid speech language.")
        }

        val started = withContext(Dispatchers.Main.immediate) {
            val voices = tts.voices.orEmpty()
                .filter { !it.isNetworkConnectionRequired && it.locale.language.equals(locale.language, true) }
                .sortedWith(compareByDescending<Voice> { it.quality }.thenBy { it.latency }.thenBy { it.name })
            if (voices.isEmpty()) {
                onState(SpeechOutputState.UNAVAILABLE)
                return@withContext null
            }

            val selected = selectLockedVoice(voices, characterId, locale)
            if (selected == null || tts.setVoice(selected) != TextToSpeech.SUCCESS) {
                onState(SpeechOutputState.UNAVAILABLE)
                return@withContext null
            }
            val prosody = characterProsody(characterId)
            // TTS engines may share the same installed timbre across personas;
            // character-specific prosody still differentiates their speaking style.
            runCatching { tts.setPitch(prosody.first) }
            runCatching { tts.setSpeechRate(prosody.second) }
            val complete = CompletableDeferred<Boolean>()
            val utteranceId = "deadshot-" + UUID.randomUUID().toString()
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String) {
                    if (id == utteranceId) {
                        onState(SpeechOutputState.SPEAKING)
                        runCatching { onPlaybackStarted?.invoke() }
                    }
                }
                override fun onDone(id: String) {
                    if (id == utteranceId && !complete.isCompleted) complete.complete(true)
                }
                @Deprecated("Deprecated by Android; required for API compatibility.")
                override fun onError(id: String) {
                    if (id == utteranceId && !complete.isCompleted) complete.complete(false)
                }
                override fun onError(id: String, errorCode: Int) {
                    if (id == utteranceId && !complete.isCompleted) complete.complete(false)
                }
                override fun onStop(id: String, interrupted: Boolean) {
                    if (id == utteranceId && !complete.isCompleted) complete.complete(false)
                }
            })
            if (tts.speak(normalized, TextToSpeech.QUEUE_FLUSH, Bundle(), utteranceId) != TextToSpeech.SUCCESS) {
                onState(SpeechOutputState.ERROR)
                return@withContext null
            }
            selected to complete
        }

        if (started == null) {
            onState(SpeechOutputState.IDLE)
            val agentVoiceNotConfigured = PersonalAgentVoiceAssignmentPolicy.isPersonalAgent(characterId) &&
                appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .getString(characterId + ".voice", null).isNullOrBlank()
            return@withLock SpeechPlaybackResult(
                false,
                languageTag = languageTag,
                reason = if (agentVoiceNotConfigured) {
                    "এই Agent-এর জন্য Settings থেকে পৃথক offline Bengali voice নির্বাচন করে Save & audition করতে হবে।"
                } else {
                    "কোনো compatible offline $languageTag voice এই ফোনে পাওয়া যায়নি, অথবা সংরক্ষিত voice আর এই TTS engine-এ নেই। Android Text-to-Speech settings থেকে voice install/refresh করুন।"
                }
            )
        }
        val (voice, deferred) = started
        val completed = try {
            withTimeout(SPEECH_TIMEOUT_MS) { deferred.await() }
        } catch (_: Exception) {
            withContext(Dispatchers.Main.immediate) { runCatching { tts.stop() } }
            false
        } finally {
            onState(SpeechOutputState.IDLE)
        }
        SpeechPlaybackResult(
            started = completed,
            voiceName = voice.name,
            languageTag = voice.locale.toLanguageTag(),
            reason = if (completed) null else "Offline TTS playback did not finish successfully."
        )
    }

    fun stop() {
        if (closed) return
        runCatching { tts.stop() }
        onState(SpeechOutputState.IDLE)
    }

    /** Stable, bounded pitch/speech-rate profile for each registered character. */
    private fun characterProsody(characterId: String): Pair<Float, Float> = when (characterId) {
        "agent.nexa" -> 0.98f to 0.96f
        "agent.muse" -> 1.12f to 1.05f
        "agent.pulse" -> 1.04f to 1.02f
        "agent.forge" -> 1.08f to 0.98f
        "agent.phantom" -> 0.91f to 0.93f
        "agent.atlas" -> 0.99f to 0.95f
        "normal" -> 1.00f to 1.00f
        "dark" -> 0.91f to 0.94f
        "researcher" -> 1.03f to 0.95f
        "historian" -> 0.94f to 0.90f
        "technologist" -> 1.08f to 1.01f
        "strategist" -> 0.99f to 0.97f
        "skeptic" -> 1.09f to 1.02f
        "creator" -> 1.12f to 1.05f
        "economist" -> 0.97f to 0.95f
        "ethicist" -> 1.02f to 0.92f
        "futurist" -> 1.14f to 1.04f
        "verifier" -> 0.90f to 0.88f
        else -> 1.00f to 1.00f
    }

    private fun selectLockedVoice(voices: List<Voice>, characterId: String, locale: Locale): Voice? {
        val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val key = characterId + ".voice"
        val engineKey = characterId + ".engine"
        val localeKey = characterId + ".locale"
        val engine = tts.defaultEngine.orEmpty()
        val locked = prefs.getString(key, null)
        val dynamicIds = prefs.all.keys.filter { it.startsWith("agent.specialist.") && it.endsWith(".voice") }
            .map { it.removeSuffix(".voice") }
        val personalAgentIds = (PersonalAgentVoiceAssignmentPolicy.characterIds + dynamicIds).distinct()
        val isPersonalAgent = PersonalAgentVoiceAssignmentPolicy.isPersonalAgent(characterId)
        val assignedToOtherAgents = personalAgentIds
            .filter { it != characterId }
            .mapNotNull { otherId -> prefs.getString(otherId + ".voice", null) }
            .toSet()
        if (locked != null) {
            if (prefs.getString(engineKey, "") != engine ||
                !prefs.getString(localeKey, "").equals(locale.toLanguageTag(), true)) return null
            // Never silently let two Personal Agents share one installed voice identity.
            if (isPersonalAgent && locked in assignedToOtherAgents) return null
            return voices.firstOrNull { it.name == locked }
        }
        // Personal Agent voices require an explicit owner assignment in Settings.
        // Do not silently choose a default voice on first conversation.
        if (isPersonalAgent && locked == null) return null
        val eligibleVoices = if (isPersonalAgent) {
            voices.filterNot { it.name in assignedToOtherAgents }
        } else voices
        // There must be a genuinely separate installed offline voice identity for each Agent.
        // Android exposes no dependable speaker-gender metadata, so this is not proof of a male timbre.
        if (eligibleVoices.isEmpty()) return null
        val preferredIndex = when (characterId) {
            "normal" -> 0
            "dark" -> 1
            else -> Math.floorMod(characterId.hashCode(), eligibleVoices.size)
        }
        val selected = eligibleVoices[preferredIndex.coerceAtMost(eligibleVoices.lastIndex)]
        val saved = prefs.edit()
            .putString(key, selected.name)
            .putString(engineKey, engine)
            .putString(localeKey, locale.toLanguageTag())
            .commit()
        return selected.takeIf { saved }
    }

    override fun close() {
        if (!closed) {
            closed = true
            runCatching { tts.stop() }
            runCatching { tts.shutdown() }
            onState(SpeechOutputState.IDLE)
        }
    }

    companion object {
        private const val PREFS = "deadshot_offline_character_voice_locks"
        private const val INIT_TIMEOUT_MS = 20_000L
        private const val SPEECH_TIMEOUT_MS = 180_000L
        private const val MAX_SPEECH_CHARS = 12_000
    }
}
