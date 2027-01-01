package com.deadshot.ai.core.agent

import com.deadshot.ai.core.audio.AndroidSpeechOutput
import com.deadshot.ai.core.brain.DataSensitivity
import com.deadshot.ai.core.brain.MasterBrain
import com.deadshot.ai.core.brain.ModelRequest
import com.deadshot.ai.core.brain.ProviderMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class AgentBoardroomStatus { IDLE, DISCUSSING, SUMMARIZING, COMPLETED, STOPPED, FAILED }

enum class AgentBoardroomMode { NORMAL_ONLY, DARK_ONLY, MIXED }

interface PersonalAgentBoardroomPersistence {
    fun loadAll(): List<AgentBoardroomSession>
    fun saveAll(sessions: List<AgentBoardroomSession>)
}

object AgentBoardroomRosterPolicy {
    fun defaultParticipantIds(mode: AgentBoardroomMode, profiles: List<PersonalAgentProfile> = PersonalAgentCatalog.all): List<String> =
        profiles.filter { profile ->
            when (mode) {
                AgentBoardroomMode.NORMAL_ONLY -> profile.mode == PersonalAgentMode.NORMAL
                AgentBoardroomMode.DARK_ONLY -> profile.mode == PersonalAgentMode.DARK
                AgentBoardroomMode.MIXED -> true
            }
        }.take(12).map { it.id }

    fun validate(mode: AgentBoardroomMode, participantIds: List<String>,
        registeredProfiles: List<PersonalAgentProfile> = PersonalAgentCatalog.all): List<PersonalAgentProfile> {
        require(participantIds.size in 2..12 && participantIds.size <= registeredProfiles.size) {
            "Choose between two and twelve registered Boardroom Agents."
        }
        require(participantIds.distinct().size == participantIds.size) {
            "Duplicate Boardroom Agent."
        }
        val profiles = participantIds.map { id ->
            registeredProfiles.firstOrNull { it.id == id } ?: throw IllegalArgumentException("Unregistered or inactive Boardroom Agent: $id")
        }
        when (mode) {
            AgentBoardroomMode.NORMAL_ONLY -> require(profiles.all { it.mode == PersonalAgentMode.NORMAL }) {
                "NORMAL_ONLY meetings cannot include DARK Agents."
            }
            AgentBoardroomMode.DARK_ONLY -> require(profiles.all { it.mode == PersonalAgentMode.DARK }) {
                "DARK_ONLY meetings cannot include NORMAL Agents."
            }
            AgentBoardroomMode.MIXED -> Unit
        }
        return profiles
    }
}

data class AgentBoardroomTurn(
    val index: Int,
    val round: Int,
    val agentId: String,
    val agentName: String,
    val statement: String,
    val voiceCharacterId: String,
    val voiceStarted: Boolean
)

data class AgentBoardroomSession(
    val id: String,
    val topic: String,
    val participantIds: List<String>,
    val mode: AgentBoardroomMode = AgentBoardroomMode.MIXED,
    val roundsRequested: Int = 1,
    val activeAgentId: String? = null,
    val activeAgentState: AgentPresenceState? = null,
    val turns: List<AgentBoardroomTurn> = emptyList(),
    val chairpersonSummary: String? = null,
    val status: AgentBoardroomStatus = AgentBoardroomStatus.DISCUSSING,
    val error: String? = null
) {
    fun minutes(): String = buildString {
        appendLine("DEADSHOT AI — PERSONAL AGENT BOARDROOM")
        appendLine("Topic: $topic")
        appendLine("Mode: ${mode.name}")
        appendLine("Rounds: ${roundsRequested}")
        appendLine("Participants: ${participantIds.joinToString(", ")}")
        appendLine("Status: ${status.name}")
        appendLine()
        turns.forEach { turn ->
            appendLine("Round ${turn.round} · ${turn.index}. ${turn.agentName}")
            appendLine(turn.statement)
            appendLine()
        }
        chairpersonSummary?.let {
            appendLine("MAIN BRAIN — CHAIRPERSON SUMMARY & PROPOSED ACTION PLAN")
            appendLine(it)
        }
        error?.let { appendLine("Execution note: $it") }
        appendLine()
        appendLine("This meeting creates recommendations only. No external action is authorized by discussion or generated minutes.")
    }.trim()
}

/**
 * Six-seat, owner-private Boardroom. Sessions and transcripts use encrypted local persistence.
 * A meeting is an advisory discussion; only an explicit owner command can start work.
 */
class PersonalAgentBoardroomRuntime(
    private val brain: MasterBrain,
    private val speech: AndroidSpeechOutput,
    private val persistence: PersonalAgentBoardroomPersistence? = null,
    private val registeredAgents: () -> List<PersonalAgentProfile> = { PersonalAgentCatalog.all }
) {
    private val mutex = Mutex()
    private val historyLock = Any()
    private val loadedSessions = persistence?.loadAll().orEmpty()
    private val restoredSessions = loadedSessions.map { session ->
        if (session.status == AgentBoardroomStatus.DISCUSSING ||
            session.status == AgentBoardroomStatus.SUMMARIZING
        ) {
            session.copy(
                status = AgentBoardroomStatus.STOPPED,
                activeAgentId = null,
                activeAgentState = null,
                error = "Meeting was interrupted by process shutdown. It was not resumed automatically."
            )
        } else session
    }
    private val mutableHistory = MutableStateFlow(restoredSessions)
    val sessionHistory: StateFlow<List<AgentBoardroomSession>> = mutableHistory.asStateFlow()
    private val mutableState = MutableStateFlow(
        AgentBoardroomSessionState(session = restoredSessions.lastOrNull())
    )
    val state: StateFlow<AgentBoardroomSessionState> = mutableState.asStateFlow()

    init {
        if (restoredSessions != loadedSessions) persistence?.saveAll(restoredSessions)
    }

    private suspend fun persistSession(session: AgentBoardroomSession) {
        withContext(NonCancellable + Dispatchers.IO) {
            synchronized(historyLock) {
                val updated = mutableHistory.value.filterNot { it.id == session.id } + session
                persistence?.saveAll(updated)
                mutableHistory.value = updated
            }
        }
    }
    @Volatile private var stopRequested = false
    @Volatile private var activeMeetingJob: Job? = null

    suspend fun convene(
        topic: String,
        participantIds: List<String>,
        mode: AgentBoardroomMode = AgentBoardroomMode.MIXED,
        rounds: Int = 2,
        speakTurns: Boolean = true
    ): AgentBoardroomSession = mutex.withLock {
        val cleanTopic = topic.trim()
        require(cleanTopic.isNotBlank() && cleanTopic.length <= 4_000) { "Boardroom topic is empty or too long." }
        require(rounds in 1..6) { "A meeting request may run between one and six discussion rounds." }
        val participants = AgentBoardroomRosterPolicy.validate(mode, participantIds, registeredAgents())
        stopRequested = false
        activeMeetingJob = currentCoroutineContext()[Job]
        var session = AgentBoardroomSession(
            id = "board-${java.util.UUID.randomUUID()}",
            topic = cleanTopic,
            participantIds = participants.map { it.id },
            mode = mode,
            roundsRequested = rounds
        )
        mutableState.value = AgentBoardroomSessionState(session = session)
        try {
            persistSession(session)
            for (round in 1..rounds) {
                if (stopRequested) break
                // Speakers are sequential. Every later member sees actual prior turns
                // from this round and must respond to the preceding arguments.
                session = session.copy(activeAgentId = null, activeAgentState = AgentPresenceState.THINKING)
                mutableState.value = AgentBoardroomSessionState(
                    session = session,
                    message = "Board members are taking turns and responding to the discussion."
                )

                for (profile in participants) {
                    if (stopRequested) break
                    val dialogueContext = session.turns.takeLast(12).joinToString("\n\n") {
                        it.agentName + ": " + it.statement
                    }
                    val prompt = PersonalAgentPromptComposer.boardroom(
                        profile = profile,
                        topic = session.topic,
                        previousTurns = dialogueContext,
                        round = round,
                        totalRounds = rounds
                    )
                    session = session.copy(
                        activeAgentId = profile.id,
                        activeAgentState = AgentPresenceState.THINKING
                    )
                    mutableState.value = AgentBoardroomSessionState(
                        session = session,
                        message = profile.displayName + " is preparing a response to preceding members."
                    )
                    val generated = brain.generate(
                        ModelRequest(
                            prompt = prompt,
                            sensitivity = DataSensitivity.PERSONAL,
                            providerMode = ProviderMode.AUTO
                        )
                    ).getOrThrow()
                    val statement = generated.text.trim()
                    require(statement.isNotBlank()) {
                        profile.displayName + " returned an empty Boardroom contribution."
                    }
                    val boundedStatement = statement.take(2_000)
                    session = session.copy(
                        activeAgentId = profile.id,
                        activeAgentState = AgentPresenceState.THINKING,
                        turns = session.turns + AgentBoardroomTurn(
                            index = session.turns.size + 1,
                            round = round,
                            agentId = profile.id,
                            agentName = profile.displayName,
                            statement = boundedStatement,
                            voiceCharacterId = profile.voiceCharacterId,
                            voiceStarted = false
                        )
                    )
                    mutableState.value = AgentBoardroomSessionState(session = session)
                    val voiceStarted = if (speakTurns) {
                        session = session.copy(activeAgentState = AgentPresenceState.SPEAKING)
                        mutableState.value = AgentBoardroomSessionState(session = session)
                        try {
                            speech.speak(
                                boundedStatement,
                                languageTag = "bn-BD",
                                characterId = profile.voiceCharacterId
                            ).started
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            false
                        }
                    } else false
                    val completedTurns = session.turns.dropLast(1) +
                        session.turns.last().copy(voiceStarted = voiceStarted)
                    session = session.copy(
                        turns = completedTurns,
                        activeAgentId = null,
                        activeAgentState = null
                    )
                    mutableState.value = AgentBoardroomSessionState(session = session)
                    persistSession(session)
                }
                if (stopRequested) break
            }

            if (stopRequested) {
                session = session.copy(
                    status = AgentBoardroomStatus.STOPPED,
                    activeAgentId = null,
                    activeAgentState = null
                )
            } else if (session.turns.size == participants.size * rounds) {
                session = session.copy(status = AgentBoardroomStatus.SUMMARIZING)
                mutableState.value = AgentBoardroomSessionState(session = session)
                val transcript = session.turns.joinToString("\n\n") { "${it.agentName}: ${it.statement}" }
                val chairPrompt = buildString {
                    appendLine("You are the Main Brain, chairperson of a private single-owner AI board.")
                    appendLine("Synthesize the following Agent discussion for the owner.")
                    appendLine("Separate consensus, disagreements, unresolved assumptions, risks and a proposed ordered action plan.")
                    appendLine("Do not claim facts are verified merely because agents agree. Do not execute or authorize actions.")
                    appendLine("End with a clear owner decision needed section. Write in Bengali.")
                    appendLine("TOPIC: ${session.topic}")
                    appendLine("DISCUSSION TRANSCRIPT:")
                    appendLine(transcript)
                }.take(12_000)
                val summary = brain.generate(
                    ModelRequest(
                        prompt = chairPrompt,
                        sensitivity = DataSensitivity.PERSONAL,
                        providerMode = ProviderMode.AUTO
                    )
                ).getOrThrow().text.trim().take(6_000)
                session = session.copy(
                    chairpersonSummary = summary,
                    status = AgentBoardroomStatus.COMPLETED,
                    activeAgentId = null,
                    activeAgentState = null
                )
            }
            persistSession(session)
            mutableState.value = AgentBoardroomSessionState(session = session)
            session
        } catch (cancelled: CancellationException) {
            speech.stop()
            session = session.copy(
                status = AgentBoardroomStatus.STOPPED,
                activeAgentId = null,
                activeAgentState = null
            )
            mutableState.value = AgentBoardroomSessionState(session = session, message = "Boardroom stopped by cancellation.")
            runCatching { persistSession(session) }
            throw cancelled
        } catch (failure: Exception) {
            speech.stop()
            session = session.copy(
                status = AgentBoardroomStatus.FAILED,
                error = failure.message ?: failure.javaClass.simpleName,
                activeAgentId = null,
                activeAgentState = null
            )
            mutableState.value = AgentBoardroomSessionState(session = session, message = session.error)
            runCatching { persistSession(session) }
            session
        } finally {
            if (activeMeetingJob === currentCoroutineContext()[Job]) activeMeetingJob = null
        }
    }

    fun hideCompletedSession() {
        val current = mutableState.value.session ?: return
        if (current.status == AgentBoardroomStatus.DISCUSSING ||
            current.status == AgentBoardroomStatus.SUMMARIZING
        ) return
        mutableState.value = AgentBoardroomSessionState()
    }

    fun stop() {
        stopRequested = true
        activeMeetingJob?.cancel(CancellationException("Boardroom stopped by owner."))
        speech.stop()
        mutableState.value = mutableState.value.copy(
            session = mutableState.value.session?.copy(
                status = AgentBoardroomStatus.STOPPED,
                activeAgentId = null,
                activeAgentState = null
            ),
            message = "Boardroom stop requested."
        )
    }
}

data class AgentBoardroomSessionState(
    val session: AgentBoardroomSession? = null,
    val message: String? = null
)
