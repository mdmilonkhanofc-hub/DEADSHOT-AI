package com.deadshot.ai.core.audio

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.Closeable
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import android.os.Handler
import android.os.Looper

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

enum class SpeechPlaybackPhase { STARTED, COMPLETED, INTERRUPTED, FAILED, UNAVAILABLE }

data class SpeechPlaybackEvent(
    val utteranceId: String,
    val characterId: String,
    val speakerId: String,
    val voiceProfileId: String,
    val boardRoleId: String?,
    val phase: SpeechPlaybackPhase,
    val voiceName: String? = null
)

/**
 * Invalidates pending and active playback requests when the owner presses Stop.
 * A request captures one generation before waiting on the playback mutex.
 */
internal class SpeechPlaybackGate {
    private val generation = AtomicLong(0L)
    fun capture(): Long = generation.get()
    fun invalidate(): Long = generation.incrementAndGet()
    fun isCurrent(token: Long): Boolean = generation.get() == token
}

/** Android platform TTS output that selects installed offline voices only. */
class AndroidSpeechOutput(
    context: Context,
    private val onPlaybackEvent: (SpeechPlaybackEvent) -> Unit = {},
    private val onState: (SpeechOutputState) -> Unit = {}
) : Closeable {
    private val appContext = context.applicationContext
    private val initResult = CompletableDeferred<Int>()
    private val playbackMutex = Mutex()
    private val playbackGate = SpeechPlaybackGate()
    private val activePlayback = AtomicReference<CompletableDeferred<Boolean>?>(null)
    private val activeInitialization = AtomicReference<CompletableDeferred<Int>?>(null)
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile private var initializedStatus: Int? = null
    private val tts = TextToSpeech(appContext) { status ->
        initializedStatus = status
        initResult.complete(status)
        activeInitialization.get()?.complete(status)
    }
    @Volatile private var closed = false

    suspend fun availableOfflineVoices(languageTag: String): List<OfflineVoiceDescriptor> =
        withContext(Dispatchers.Main.immediate) {
            AudioPipelineDiagnostics.report(
                AudioPipelineStage.OFFLINE_TTS_INITIALIZATION,
                AudioPipelineStatus.CHECKING,
                "Checking Android offline Text-to-Speech engine."
            )
            if (closed || withTimeout(INIT_TIMEOUT_MS) { initResult.await() } != TextToSpeech.SUCCESS) {
                AudioPipelineDiagnostics.report(
                    AudioPipelineStage.OFFLINE_TTS_INITIALIZATION,
                    AudioPipelineStatus.UNAVAILABLE,
                    "Android Text-to-Speech did not initialize."
                )
                return@withContext emptyList()
            }
            AudioPipelineDiagnostics.report(
                AudioPipelineStage.OFFLINE_TTS_INITIALIZATION,
                AudioPipelineStatus.READY,
                "Android Text-to-Speech engine initialized."
            )
            val language = Locale.forLanguageTag(languageTag)
            if (language.language.isBlank() || language.language == "und") {
                AudioPipelineDiagnostics.report(
                    AudioPipelineStage.OFFLINE_TTS_VOICE,
                    AudioPipelineStatus.UNAVAILABLE,
                    "The requested offline voice language tag is invalid."
                )
                return@withContext emptyList()
            }
            val voices = tts.voices.orEmpty()
                .filter { !it.isNetworkConnectionRequired && it.locale.language.equals(language.language, true) }
                .sortedWith(compareByDescending<Voice> { it.quality }.thenBy { it.latency }.thenBy { it.name })
                .distinctBy { it.name }
                .map { OfflineVoiceDescriptor(it.name, it.locale.toLanguageTag(), it.quality, it.latency) }
            AudioPipelineDiagnostics.report(
                AudioPipelineStage.OFFLINE_TTS_VOICE,
                if (voices.isEmpty()) AudioPipelineStatus.UNAVAILABLE else AudioPipelineStatus.READY,
                if (voices.isEmpty()) "No installed offline voice matches $languageTag."
                else "${voices.size} installed offline voice(s) match $languageTag."
            )
            voices
        }

    suspend fun speak(
        text: String,
        languageTag: String = "bn-BD",
        characterId: String = "normal",
        voiceProfileId: String = characterId,
        speakerId: String = "speaker.$characterId",
        boardRoleId: String? = null,
        playbackGuard: () -> Boolean = { true }
    ): SpeechPlaybackResult {
        val requestGeneration = playbackGate.capture()
        return playbackMutex.withLock {
        if (closed || !playbackGate.isCurrent(requestGeneration)) {
            return@withLock SpeechPlaybackResult(
                false, languageTag = languageTag,
                reason = "Speech playback was cancelled before it could start."
            )
        }
        val normalized = text.trim()
        if (normalized.isBlank()) {
            return@withLock SpeechPlaybackResult(false, languageTag = languageTag, reason = "Speech text is empty.")
        }
        if (!characterId.matches(Regex("[a-z][a-z0-9._-]{1,63}")) ||
            !voiceProfileId.matches(Regex("[A-Za-z0-9._-]{1,80}")) ||
            !speakerId.matches(Regex("[A-Za-z][A-Za-z0-9._-]{1,79}")) ||
            (boardRoleId != null && !boardRoleId.matches(Regex("[a-z][a-z0-9._-]{1,63}")))
        ) {
            return@withLock SpeechPlaybackResult(false, languageTag = languageTag, reason = "Invalid character or voice profile.")
        }
        AudioPipelineDiagnostics.report(
            AudioPipelineStage.OFFLINE_TTS_INITIALIZATION,
            AudioPipelineStatus.CHECKING,
            "Initializing Android Text-to-Speech before offline playback."
        )
        val initWait = CompletableDeferred<Int>()
        activeInitialization.set(initWait)
        initializedStatus?.let { initWait.complete(it) }
        if (!playbackGate.isCurrent(requestGeneration)) {
            activeInitialization.compareAndSet(initWait, null)
            return@withLock SpeechPlaybackResult(
                false, languageTag = languageTag,
                reason = "Speech playback was cancelled during Android TTS initialization."
            )
        }
        val initStatus = try {
            withTimeout(INIT_TIMEOUT_MS) { initWait.await() }
        } catch (cancelled: CancellationException) {
            // Distinguish a local initialization timeout from owner/caller cancellation.
            currentCoroutineContext().ensureActive()
            AudioPipelineDiagnostics.report(
                AudioPipelineStage.OFFLINE_TTS_INITIALIZATION,
                AudioPipelineStatus.UNAVAILABLE,
                "Android TTS initialization timed out."
            )
            onState(SpeechOutputState.UNAVAILABLE)
            return@withLock SpeechPlaybackResult(false, languageTag = languageTag, reason = "Android TTS did not initialize.")
        } catch (_: Exception) {
            onState(SpeechOutputState.UNAVAILABLE)
            return@withLock SpeechPlaybackResult(false, languageTag = languageTag, reason = "Android TTS did not initialize.")
        } finally {
            activeInitialization.compareAndSet(initWait, null)
        }
        if (!playbackGate.isCurrent(requestGeneration)) {
            onState(SpeechOutputState.IDLE)
            return@withLock SpeechPlaybackResult(
                false, languageTag = languageTag,
                reason = "Speech playback was cancelled during Android TTS initialization."
            )
        }
        if (closed || initStatus != TextToSpeech.SUCCESS) {
            AudioPipelineDiagnostics.report(
                AudioPipelineStage.OFFLINE_TTS_INITIALIZATION,
                AudioPipelineStatus.FAILED,
                "Android TTS initialization returned an unsuccessful status."
            )
            onState(SpeechOutputState.UNAVAILABLE)
            return@withLock SpeechPlaybackResult(false, languageTag = languageTag, reason = "Android TTS is unavailable.")
        }

        val locale = Locale.forLanguageTag(languageTag)
        if (locale.language.isBlank() || locale.language == "und") {
            onState(SpeechOutputState.ERROR)
            return@withLock SpeechPlaybackResult(false, languageTag = languageTag, reason = "Invalid speech language.")
        }
        // Android TTS engines impose a per-utterance input limit. Split long
        // replies at natural boundaries rather than dropping the owner's answer.
        val speechChunks = splitSpeechText(normalized, TextToSpeech.getMaxSpeechInputLength())
        if (speechChunks.isEmpty()) {
            return@withLock SpeechPlaybackResult(false, languageTag = languageTag, reason = "Speech text is empty.")
        }

        var rejectedByPlaybackGuard = false
        var startEventEmitted = false
        var terminalEventEmitted = false
        val eventLock = Any()
        val utteranceId = "deadshot-" + UUID.randomUUID().toString()
        val chunkIds = speechChunks.indices.map { "$utteranceId-$it" }
        val firstChunkId = chunkIds.first()
        val finalChunkId = chunkIds.last()
        val chunkIdSet = chunkIds.toSet()
        fun terminalWasEmitted(): Boolean = synchronized(eventLock) {
            terminalEventEmitted
        }

        fun emitPlayback(phase: SpeechPlaybackPhase, voiceName: String? = null) {
            val shouldEmit = synchronized(eventLock) {
                if (phase == SpeechPlaybackPhase.STARTED) {
                    if (startEventEmitted || terminalEventEmitted) false else {
                        startEventEmitted = true
                        true
                    }
                } else {
                    if (terminalEventEmitted) false else {
                        terminalEventEmitted = true
                        true
                    }
                }
            }
            if (!shouldEmit) return
            runCatching {
                onPlaybackEvent(
                    SpeechPlaybackEvent(
                        utteranceId = utteranceId,
                        characterId = characterId,
                        speakerId = speakerId,
                        voiceProfileId = voiceProfileId,
                        boardRoleId = boardRoleId,
                        phase = phase,
                        voiceName = voiceName
                    )
                )
            }
        }
        val started = withContext(Dispatchers.Main.immediate) {
            if (closed || !playbackGate.isCurrent(requestGeneration) || !playbackGuard()) {
                rejectedByPlaybackGuard = true
                return@withContext null
            }
            val voices = tts.voices.orEmpty()
                .filter { !it.isNetworkConnectionRequired && it.locale.language.equals(locale.language, true) }
                .sortedWith(compareByDescending<Voice> { it.quality }.thenBy { it.latency }.thenBy { it.name })
                .distinctBy { it.name }
            if (voices.isEmpty()) {
                AudioPipelineDiagnostics.report(
                    AudioPipelineStage.OFFLINE_TTS_VOICE,
                    AudioPipelineStatus.UNAVAILABLE,
                    "No installed offline voice matches $languageTag."
                )
                onState(SpeechOutputState.UNAVAILABLE)
                return@withContext null
            }

            val selected = selectLockedVoice(voices, characterId, locale, voiceProfileId)
            if (selected == null || tts.setVoice(selected) != TextToSpeech.SUCCESS) {
                AudioPipelineDiagnostics.report(
                    AudioPipelineStage.OFFLINE_TTS_VOICE,
                    AudioPipelineStatus.FAILED,
                    "The selected character voice could not be activated."
                )
                onState(SpeechOutputState.UNAVAILABLE)
                return@withContext null
            }
            AudioPipelineDiagnostics.report(
                AudioPipelineStage.OFFLINE_TTS_VOICE,
                AudioPipelineStatus.READY,
                "Selected installed offline voice: " + selected.name
            )
            val prosody = CharacterVoicePolicy.prosody(characterId)
            // Prosody complements, but never substitutes for, the member's
            // separately locked installed voice identity.
            runCatching { tts.setPitch(prosody.pitch) }
            runCatching { tts.setSpeechRate(prosody.speechRate) }
            val complete = CompletableDeferred<Boolean>()
            activePlayback.set(complete)
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String) {
                    if (id == firstChunkId) {
                        AudioPipelineDiagnostics.report(
                            AudioPipelineStage.OFFLINE_TTS_PLAYBACK,
                            AudioPipelineStatus.RUNNING,
                            "Android TTS began offline playback."
                        )
                        onState(SpeechOutputState.SPEAKING)
                        emitPlayback(SpeechPlaybackPhase.STARTED, selected.name)
                    }
                }
                override fun onDone(id: String) {
                    if (id == finalChunkId && !complete.isCompleted) {
                        // Publish the terminal event before resuming the waiting coroutine.
                        AudioPipelineDiagnostics.report(
                            AudioPipelineStage.OFFLINE_TTS_PLAYBACK,
                            AudioPipelineStatus.SUCCEEDED,
                            "Android TTS completed every queued speech chunk."
                        )
                        emitPlayback(SpeechPlaybackPhase.COMPLETED, selected.name)
                        complete.complete(true)
                    }
                }
                @Deprecated("Deprecated by Android; required for API compatibility.")
                override fun onError(id: String) {
                    if (id in chunkIdSet && !complete.isCompleted) {
                        AudioPipelineDiagnostics.report(
                            AudioPipelineStage.OFFLINE_TTS_PLAYBACK,
                            AudioPipelineStatus.FAILED,
                            "Android TTS reported a playback error."
                        )
                        emitPlayback(SpeechPlaybackPhase.FAILED, selected.name)
                        complete.complete(false)
                    }
                }
                override fun onError(id: String, errorCode: Int) {
                    if (id in chunkIdSet && !complete.isCompleted) {
                        emitPlayback(SpeechPlaybackPhase.FAILED, selected.name)
                        complete.complete(false)
                    }
                }
                override fun onStop(id: String, interrupted: Boolean) {
                    if (id in chunkIdSet && !complete.isCompleted) {
                        AudioPipelineDiagnostics.report(
                            AudioPipelineStage.OFFLINE_TTS_PLAYBACK,
                            AudioPipelineStatus.FAILED,
                            "Android TTS playback was interrupted."
                        )
                        emitPlayback(SpeechPlaybackPhase.INTERRUPTED, selected.name)
                        complete.complete(false)
                    }
                }
            })
            speechChunks.forEachIndexed { index, chunk ->
                if (closed || !playbackGate.isCurrent(requestGeneration) || !playbackGuard()) {
                    rejectedByPlaybackGuard = true
                    complete.complete(false)
                    activePlayback.compareAndSet(complete, null)
                    runCatching { tts.stop() }
                    onState(SpeechOutputState.IDLE)
                    return@withContext null
                }
                val queueMode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                val status = tts.speak(chunk, queueMode, Bundle(), chunkIds[index])
                if (status != TextToSpeech.SUCCESS) {
                    AudioPipelineDiagnostics.report(
                        AudioPipelineStage.OFFLINE_TTS_PLAYBACK,
                        AudioPipelineStatus.FAILED,
                        "Android TTS rejected an utterance for playback."
                    )
                    complete.complete(false)
                    activePlayback.compareAndSet(complete, null)
                    runCatching { tts.stop() }
                    onState(SpeechOutputState.ERROR)
                    emitPlayback(SpeechPlaybackPhase.FAILED, selected.name)
                    return@withContext null
                }
            }
            selected to complete
        }

        if (started == null) {
            if (!rejectedByPlaybackGuard) {
                AudioPipelineDiagnostics.report(
                    AudioPipelineStage.OFFLINE_TTS_PLAYBACK,
                    AudioPipelineStatus.UNAVAILABLE,
                    "Offline speech did not start because no compatible local voice was available."
                )
            }
            onState(SpeechOutputState.IDLE)
            if (!rejectedByPlaybackGuard) emitPlayback(SpeechPlaybackPhase.UNAVAILABLE)
            return@withLock SpeechPlaybackResult(
                false,
                languageTag = languageTag,
                reason = if (rejectedByPlaybackGuard) {
                    "Speech playback was cancelled before the voice output started."
                } else {
                    "কোনো compatible offline $languageTag voice এই ফোনে পাওয়া যায়নি। Android Text-to-Speech settings-এ offline voice install করুন।"
                }
            )
        }
        val (voice, deferred) = started
        val playbackTimeoutMillis = SPEECH_TIMEOUT_MS * speechChunks.size.toLong()
        val completed = try {
            // Each bounded platform utterance receives its own timeout allowance;
            // total reply length is not constrained by one global speech timeout.
            withTimeout(playbackTimeoutMillis) { deferred.await() }
        } catch (cancelled: CancellationException) {
            withContext(Dispatchers.Main.immediate) { runCatching { tts.stop() } }
            if (!terminalWasEmitted()) emitPlayback(SpeechPlaybackPhase.INTERRUPTED, voice.name)
            // The timeout child may cancel itself while the owner coroutine remains active.
            // Propagate only an actual caller cancellation to the caller.
            currentCoroutineContext().ensureActive()
            false
        } catch (_: Exception) {
            withContext(Dispatchers.Main.immediate) { runCatching { tts.stop() } }
            if (!terminalEventEmitted) emitPlayback(SpeechPlaybackPhase.INTERRUPTED, voice.name)
            false
        } finally {
            activePlayback.compareAndSet(deferred, null)
            onState(SpeechOutputState.IDLE)
        }
        if (!completed && !terminalWasEmitted()) {
            emitPlayback(SpeechPlaybackPhase.INTERRUPTED, voice.name)
        }
        if (!completed && AudioPipelineDiagnostics.snapshot().none {
                it.stage == AudioPipelineStage.OFFLINE_TTS_PLAYBACK &&
                    it.status == AudioPipelineStatus.FAILED
            }) {
            AudioPipelineDiagnostics.report(
                AudioPipelineStage.OFFLINE_TTS_PLAYBACK,
                AudioPipelineStatus.FAILED,
                "Offline TTS playback did not complete before its timeout."
            )
        }
        SpeechPlaybackResult(
            started = completed,
            voiceName = voice.name,
            languageTag = voice.locale.toLanguageTag(),
            reason = if (completed) null else "Offline TTS playback did not finish successfully."
        )
        }
    }

    fun stop() = stopPlayback()

    private fun splitSpeechText(text: String, platformMaximum: Int): List<String> {
        val maximum = platformMaximum.takeIf { it > 0 } ?: FALLBACK_UTTERANCE_CHARS
        val chunks = ArrayList<String>()
        var start = 0
        while (start < text.length) {
            var end = minOf(start + maximum, text.length)
            if (end < text.length) {
                val preferredBoundary = maxOf(
                    text.lastIndexOfAny(charArrayOf('.', '!', '?', '।', '\n'), end - 1),
                    text.lastIndexOf(' ', end - 1)
                )
                if (preferredBoundary >= start + maximum / 2) end = preferredBoundary + 1
            }
            val chunk = text.substring(start, end).trim()
            if (chunk.isNotEmpty()) chunks += chunk
            start = end
            while (start < text.length && text[start].isWhitespace()) start++
        }
        return chunks
    }

    private fun selectLockedVoice(
        voices: List<Voice>,
        characterId: String,
        locale: Locale,
        voiceProfileId: String
    ): Voice? {
        // The two lead characters and six Board agents own the eight reserved
        // voices. Debate-only experts reuse the appropriate lead voice; dynamic
        // agents may claim only additional surplus voices.
        val slotOwner = CharacterVoicePolicy.voiceSlotOwnerCharacterId(characterId)
        val isDynamicAgent = CharacterVoicePolicy.isDynamicAgentCharacter(characterId)
        if (slotOwner == null && !isDynamicAgent) return null
        val reservedSlots = CharacterVoicePolicy.reservedVoiceSlotCount()
        if (voices.size < reservedSlots) return null
        if (isDynamicAgent && voices.size <= reservedSlots) return null

        val lockProfileId = CharacterVoicePolicy.voiceLockProfileId(characterId, voiceProfileId)
        val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        releaseLegacyDebateVoiceLocks(prefs)
        val key = lockProfileId + ".voice"
        val engineKey = lockProfileId + ".engine"
        val localeKey = lockProfileId + ".locale"
        // Remove obsolete per-expert locks left by the former 18-voice policy.
        // They are app-owned preferences and otherwise could reserve a surplus
        // timbre or make the shared lead voice appear to be already claimed.
        if (lockProfileId != voiceProfileId) {
            prefs.edit()
                .remove(voiceProfileId + ".voice")
                .remove(voiceProfileId + ".engine")
                .remove(voiceProfileId + ".locale")
                .commit()
        }
        val engine = tts.defaultEngine.orEmpty()
        val locked = prefs.getString(key, null)
        if (locked != null) {
            if (prefs.getString(engineKey, "") != engine ||
                !prefs.getString(localeKey, "").equals(locale.toLanguageTag(), true) ||
                isVoiceClaimedByAnotherProfile(prefs, key, locked, engine, locale.toLanguageTag())
            ) return null
            return voices.firstOrNull { it.name == locked }
        }
        val preferredIndex = slotOwner?.let {
            CharacterVoicePolicy.preferredVoiceIndex(it, voices.size)
        }
        val selected = if (preferredIndex != null) {
            voices[preferredIndex]
        } else {
            // Only explicitly registered dynamic agents may claim surplus voices.
            // Unassigned built-in specialist/debate profiles remain silent instead
            // of consuming an agent's dedicated voice.
            voices.drop(reservedSlots).firstOrNull { candidate ->
                !isVoiceClaimedByAnotherProfile(
                    prefs, key, candidate.name, engine, locale.toLanguageTag()
                )
            } ?: return null
        }
        if (isVoiceClaimedByAnotherProfile(prefs, key, selected.name, engine, locale.toLanguageTag())) {
            return null
        }
        val saved = prefs.edit()
            .putString(key, selected.name)
            .putString(engineKey, engine)
            .putString(localeKey, locale.toLanguageTag())
            .commit()
        return selected.takeIf { saved }
    }

    /**
     * Older builds assigned separate locks to debate-only character profiles.
     * Those identities now reuse Normal/Dark, so release their obsolete locks
     * once before voice selection to keep genuinely surplus timbres available
     * for newly registered dynamic agents.
     */
    private fun releaseLegacyDebateVoiceLocks(
        preferences: android.content.SharedPreferences
    ) {
        val legacyProfiles = listOf(
            "researcher", "historian", "technologist", "strategist", "skeptic",
            "creator", "economist", "ethicist", "futurist", "verifier"
        )
        val editor = preferences.edit()
        legacyProfiles.forEach { profile ->
            val key = "voice.bn-BD.$profile"
            editor.remove("$key.voice")
                .remove("$key.engine")
                .remove("$key.locale")
        }
        editor.apply()
    }

    private fun isVoiceClaimedByAnotherProfile(
        preferences: android.content.SharedPreferences,
        currentVoiceKey: String,
        voiceName: String,
        engine: String,
        localeTag: String
    ): Boolean = preferences.all.keys.asSequence()
        .filter { it.endsWith(".voice") && it != currentVoiceKey }
        .any { otherVoiceKey ->
            val profileId = otherVoiceKey.removeSuffix(".voice")
            preferences.getString(otherVoiceKey, null) == voiceName &&
                preferences.getString("$profileId.engine", "") == engine &&
                preferences.getString("$profileId.locale", "").equals(localeTag, true)
        }

    /** Stops the active utterance; the TTS listener emits INTERRUPTED for its exact speaker. */
    fun stopPlayback() {
        playbackGate.invalidate()
        activeInitialization.getAndSet(null)?.complete(TextToSpeech.ERROR)
        activePlayback.getAndSet(null)?.complete(false)
        // Serialize platform calls on Android's main looper. A stop posted while speak()
        // is queueing utterances runs immediately after that Main.immediate block and stops
        // anything it just queued.
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runCatching { tts.stop() }
        } else {
            mainHandler.post { runCatching { tts.stop() } }
        }
        onState(SpeechOutputState.IDLE)
    }

    override fun close() {
        if (!closed) {
            closed = true
            initResult.complete(TextToSpeech.ERROR)
            playbackGate.invalidate()
            activeInitialization.getAndSet(null)?.complete(TextToSpeech.ERROR)
            activePlayback.getAndSet(null)?.complete(false)
            initializedStatus = TextToSpeech.ERROR
            val release = {
                runCatching { tts.stop() }
                runCatching { tts.shutdown() }
            }
            if (Looper.myLooper() == Looper.getMainLooper()) release()
            else mainHandler.post { release() }
            onState(SpeechOutputState.IDLE)
        }
    }

    companion object {
        private const val PREFS = "deadshot_offline_character_voice_locks"
        private const val INIT_TIMEOUT_MS = 20_000L
        private const val SPEECH_TIMEOUT_MS = 180_000L
        private const val FALLBACK_UTTERANCE_CHARS = 3_500
    }
}
