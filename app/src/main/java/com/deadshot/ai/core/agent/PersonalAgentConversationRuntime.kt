package com.deadshot.ai.core.agent

import com.deadshot.ai.core.audio.AndroidSpeechOutput
import com.deadshot.ai.core.data.ChatRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class PersonalAgentConversationReply(
    val agentId: String,
    val agentName: String,
    val text: String,
    val voiceCompleted: Boolean,
    val voiceReason: String? = null,
    val intent: AgentRequestIntent = AgentRequestIntent.CONVERSATION
)

/**
 * One-to-one owner ↔ employee conversation runtime.
 * Each Agent owns a private transcript partition and explicit live presence state.
 * Conversation and task execution are separate routes; only task requests enter the
 * registered-skill workflow executor, which remains governed by Sentinel and approvals.
 */
class PersonalAgentConversationRuntime(
    private val router: PersonalAgentCommandRouter,
    private val chats: ChatRepository,
    private val speech: AndroidSpeechOutput,
    private val memory: EncryptedPersonalAgentMemoryStore
) {
    private val mutexByAgent = java.util.concurrent.ConcurrentHashMap<String, Mutex>().apply {
        PersonalAgentCatalog.all.forEach { put(it.id, Mutex()) }
    }
    private val mutableActiveAgentId = MutableStateFlow<String?>(null)
    private val mutablePresenceStates = MutableStateFlow(
        router.allProfiles().associate { it.id to AgentPresenceState.IDLE }
    )
    private val performanceTracker = PersonalAgentPerformanceTracker()
    val activeAgentId: StateFlow<String?> = mutableActiveAgentId.asStateFlow()
    val presenceStates: StateFlow<Map<String, AgentPresenceState>> = mutablePresenceStates.asStateFlow()
    val performanceMetrics = performanceTracker.metrics

    fun activate(agentId: String) {
        require(router.profile(agentId) != null) { "Unknown Personal Agent." }
        updatePresence(agentId, AgentPresenceState.ENTERING)
        mutableActiveAgentId.value = agentId
    }

    fun setListening(agentId: String, listening: Boolean) {
        if (PersonalAgentCatalog.find(agentId) == null) return
        val next = if (listening) AgentPresenceState.LISTENING else AgentPresenceState.IDLE
        updatePresence(agentId, next)
    }

    fun beginDismiss() {
        val previous = mutableActiveAgentId.value
        if (previous != null) {
            mutablePresenceStates.value = mutablePresenceStates.value + (previous to AgentPresenceState.EXITING)
        }
        speech.stop()
    }

    fun dismiss() {
        val previous = mutableActiveAgentId.value
        if (previous != null) {
            mutablePresenceStates.value = mutablePresenceStates.value + (previous to AgentPresenceState.IDLE)
        }
        mutableActiveAgentId.value = null
        speech.stop()
    }

    private fun updatePresence(agentId: String, next: AgentPresenceState) {
        // A late workflow/TTS callback cannot cancel an owner-requested exit transition.
        if (mutablePresenceStates.value[agentId] == AgentPresenceState.EXITING &&
            next != AgentPresenceState.EXITING
        ) return
        mutablePresenceStates.value = mutablePresenceStates.value + (agentId to next)
    }

    suspend fun send(
        agentId: String,
        ownerText: String,
        speakReply: Boolean = true
    ): PersonalAgentConversationReply {
        val profile = PersonalAgentCatalog.find(agentId)
            ?: throw IllegalArgumentException("Unknown Personal Agent.")
        val clean = ownerText.trim()
        require(clean.isNotBlank() && clean.length <= MAX_TURN_CHARS) {
            "Conversation message is empty or exceeds the allowed limit."
        }
        val mutex = mutexByAgent.computeIfAbsent(agentId) { Mutex() }
        return mutex.withLock {
            val startedAtMillis = System.currentTimeMillis()
            val intent = PersonalAgentRequestClassifier.classify(clean)
            var voiceAttempted = false
            activate(agentId)
            try {
                val userSource = "personal-agent:" + agentId + ":user"
            val assistantSource = "personal-agent:" + agentId + ":assistant"
            chats.add("user", clean, userSource)

            // Retrieve only this Agent's separately encrypted Android Keystore partition.
            val memoryPartition = memory.partition(agentId)
            val previous = memoryPartition.recent(MAX_AGENT_TURNS)
            val context = previous.joinToString("\n\n") { turn ->
                (if (turn.role == "owner") "OWNER" else profile.displayName) +
                    ": " + turn.text.take(MAX_TURN_CHARS)
            }.take(MAX_CONTEXT_CHARS)
            memoryPartition.append(role = "owner", text = clean)

            updatePresence(
                agentId,
                if (intent == AgentRequestIntent.EXECUTION) AgentPresenceState.WORKING
                else AgentPresenceState.THINKING
            )
                val result = router.handle(
                    agentId = agentId,
                    ownerMessage = clean,
                    priorContext = context
                )
                val response = result.text.trim().take(MAX_RESPONSE_CHARS)
                require(response.isNotBlank()) { "The Agent returned an empty response." }
                chats.add("assistant", response, assistantSource)
                // Keep the full answer in chat; the private memory partition has a 4,000-char turn cap.
                memoryPartition.append(role = "agent", text = response.take(MAX_TURN_CHARS))

                var voiceCompleted = false
                var voiceReason: String? = null
                if (speakReply) {
                    voiceAttempted = true
                    try {
                        val voice = speech.speak(
                            response,
                            languageTag = "bn-BD",
                            characterId = profile.voiceCharacterId,
                            onPlaybackStarted = { updatePresence(agentId, AgentPresenceState.SPEAKING) }
                        )
                        voiceCompleted = voice.started
                        voiceReason = voice.reason
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        voiceReason = failure.message ?: failure.javaClass.simpleName
                    }
                }
                updatePresence(agentId, AgentPresenceState.REPORTING)
                performanceTracker.recordCompleted(
                    agentId = agentId,
                    intent = intent,
                    execution = result.execution,
                    voiceAttempted = voiceAttempted,
                    voiceCompleted = voiceCompleted,
                    latencyMillis = System.currentTimeMillis() - startedAtMillis
                )
                val finalPresence = when {
                    intent == AgentRequestIntent.CONVERSATION -> AgentPresenceState.REPORTING
                    result.execution?.independentlyVerified == true -> AgentPresenceState.SUCCESS
                    result.execution?.status?.name == "FAILED" -> AgentPresenceState.ERROR
                    else -> AgentPresenceState.WAITING
                }
                if (mutablePresenceStates.value[agentId] != AgentPresenceState.EXITING) {
                    updatePresence(agentId, finalPresence)
                    delay(FINAL_STATE_DISPLAY_MILLIS)
                }
                PersonalAgentConversationReply(
                    agentId = agentId,
                    agentName = profile.displayName,
                    text = response,
                    voiceCompleted = voiceCompleted,
                    voiceReason = voiceReason,
                    intent = intent
                )
            } catch (cancelled: CancellationException) {
                if (mutablePresenceStates.value[agentId] != AgentPresenceState.EXITING) {
                    updatePresence(agentId, AgentPresenceState.IDLE)
                }
                throw cancelled
            } catch (failure: Exception) {
                performanceTracker.recordFailed(
                    agentId = agentId,
                    intent = intent,
                    latencyMillis = System.currentTimeMillis() - startedAtMillis
                )
                if (mutablePresenceStates.value[agentId] != AgentPresenceState.EXITING) {
                    updatePresence(agentId, AgentPresenceState.ERROR)
                }
                throw failure
            } finally {
                // Do not overwrite an in-flight reverse transition with IDLE.
                if (mutablePresenceStates.value[agentId] != AgentPresenceState.EXITING) {
                    mutablePresenceStates.value = mutablePresenceStates.value + (agentId to AgentPresenceState.IDLE)
                }
            }
        }
    }

    companion object {
        private const val MAX_TURN_CHARS = 4_000
        private const val MAX_RESPONSE_CHARS = 6_000
        private const val MAX_CONTEXT_CHARS = 8_000
        private const val MAX_AGENT_TURNS = 16
        private const val FINAL_STATE_DISPLAY_MILLIS = 420L
    }
}
