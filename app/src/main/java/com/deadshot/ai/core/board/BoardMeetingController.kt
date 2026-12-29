package com.deadshot.ai.core.board

import com.deadshot.ai.core.agent.AgentExecutionStatus
import com.deadshot.ai.core.agent.AgentVerificationReceipt
import com.deadshot.ai.core.agent.AgentWorkerResult
import java.util.LinkedHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class BoardMeetingStatus { CREATED, ACTIVE, PAUSED, ENDING, ENDED, STOPPED, FAILED }
enum class BoardMemberState {
    IDLE, LISTENING, THINKING, SPEAKING, CHALLENGING, AGREEING, DISAGREEING,
    WAITING_APPROVAL, VERIFYING, RESULT_READY, BLOCKED, FAILED, PAUSED
}
enum class BoardTurnKind { OWNER, MEMBER }

data class BoardAgendaItem(val id: String, val title: String, val objective: String) {
    init {
        require(id.matches(Regex("[A-Za-z0-9._-]{1,64}")))
        require(title.isNotBlank() && title.length <= 180)
        require(objective.isNotBlank() && objective.length <= 600)
    }
}

data class BoardMeetingTurn(
    val index: Long,
    val kind: BoardTurnKind,
    val characterId: String,
    val speakerId: String,
    val roleId: String?,
    val text: String,
    val evidenceIds: List<String>,
    val createdAtEpochMillis: Long,
    val taskId: String? = null,
    val executionStatus: AgentExecutionStatus? = null,
    val adapterId: String? = null,
    val adapterVersion: String? = null,
    val verificationReceipt: AgentVerificationReceipt? = null
)

data class BoardMeetingSession(
    val id: String,
    val teamId: BoardTeamId,
    val topic: String,
    val participantIds: List<String>,
    val agenda: List<BoardAgendaItem>,
    val turns: List<BoardMeetingTurn> = emptyList(),
    val status: BoardMeetingStatus = BoardMeetingStatus.CREATED,
    val activeSpeakerId: String? = null,
    val memberStates: Map<String, BoardMemberState> = emptyMap(),
    val decisions: List<String> = emptyList(),
    val disagreements: List<String> = emptyList(),
    val unresolvedItems: List<String> = emptyList(),
    val minutes: String? = null,
    val createdAtEpochMillis: Long = System.currentTimeMillis(),
    val updatedAtEpochMillis: Long = createdAtEpochMillis
)

interface BoardMeetingPersistence {
    fun loadAll(): List<BoardMeetingSession>
    fun saveAll(sessions: List<BoardMeetingSession>)
}

/**
 * Board Meeting lifecycle/speaker-state contract. Worker dispatch, Android
 * Keystore persistence and Compose UI are separate integration layers.
 */
class BoardMeetingController(
    private val roster: BoardRosterResolver,
    private val persistence: BoardMeetingPersistence? = null
) {
    private val sessions = LinkedHashMap<String, BoardMeetingSession>()
    private val mutableSessionSnapshots = MutableStateFlow<List<BoardMeetingSession>>(emptyList())
    val sessionSnapshots: StateFlow<List<BoardMeetingSession>> = mutableSessionSnapshots.asStateFlow()
    private var persistenceFailure: String? = null

    val recoveryError: String?
        @Synchronized get() = persistenceFailure

    init {
        try {
            val restored = persistence?.loadAll().orEmpty()
            require(restored.map { it.id }.distinct().size == restored.size) {
                "Persisted Board Meeting IDs are duplicated."
            }
            restored.forEach { saved ->
                validateRestored(saved)
                val recovered = if (saved.activeSpeakerId != null || saved.status == BoardMeetingStatus.ACTIVE) {
                    saved.copy(
                        status = BoardMeetingStatus.PAUSED,
                        activeSpeakerId = null,
                        memberStates = saved.participantIds.associateWith { BoardMemberState.PAUSED }
                    )
                } else saved
                sessions[recovered.id] = recovered
            }
            mutableSessionSnapshots.value = sessions.values.toList()
        } catch (failure: Exception) {
            sessions.clear()
            persistenceFailure = failure.message ?: failure.javaClass.simpleName
        }
    }

    @Synchronized
    fun create(id: String, team: BoardTeamId, topic: String, agenda: List<BoardAgendaItem>): BoardMeetingSession {
        require(id.matches(Regex("board-[A-Fa-f0-9-]{36}")))
        require(topic.isNotBlank() && topic.length <= MAX_TOPIC_CHARS)
        require(agenda.isNotEmpty() && agenda.size <= MAX_AGENDA_ITEMS)
        require(agenda.map { it.id }.distinct().size == agenda.size)
        check(persistenceFailure == null) { "Board Meeting persistence is unavailable: ${persistenceFailure.orEmpty()}" }
        require(sessions[id] == null) { "Board Meeting already exists." }
        require(sessions.values.none { it.status in ACTIVE_STATUSES }) {
            "Only one Board Meeting may be active or paused at a time."
        }
        val members = roster.resolve(team).members
        val now = System.currentTimeMillis()
        val session = BoardMeetingSession(
            id, team, topic, members.map { it.profile.characterId }, agenda.toList(),
            memberStates = members.associate { it.profile.characterId to BoardMemberState.IDLE },
            createdAtEpochMillis = now, updatedAtEpochMillis = now
        )
        commit(session)
        return session
    }

    @Synchronized
    fun activate(id: String) = update(id) { current ->
        require(current.status == BoardMeetingStatus.CREATED)
        current.copy(status = BoardMeetingStatus.ACTIVE, memberStates = current.participantIds.associateWith { BoardMemberState.LISTENING })
    }

    @Synchronized
    fun setMemberState(id: String, characterId: String, next: BoardMemberState) = update(id) { current ->
        require(current.status == BoardMeetingStatus.ACTIVE)
        require(characterId in current.participantIds)
        require(next !in setOf(BoardMemberState.SPEAKING, BoardMemberState.IDLE)) {
            "SPEAKING requires a validated playback event; IDLE is reserved for inactive members."
        }
        current.copy(memberStates = current.memberStates + (characterId to next))
    }

    /** Invoke only after TTS playback actually starts for this registered speaker. */
    @Synchronized
    fun beginMemberPlayback(id: String, characterId: String, roleId: String) = update(id) { current ->
        require(current.status == BoardMeetingStatus.ACTIVE)
        require(current.activeSpeakerId == null) { "A Board Meeting already has an active speaker." }
        val member = roster.resolve(current.teamId).members.firstOrNull { it.profile.characterId == characterId }
            ?: error("Character is not on this Board.")
        require(member.roles.any { it.roleId == roleId }) { "Role is not assigned to this Board member." }
        current.copy(
            activeSpeakerId = member.profile.speakerId,
            memberStates = current.participantIds.associateWith {
                if (it == characterId) BoardMemberState.SPEAKING else BoardMemberState.LISTENING
            }
        )
    }

    @Synchronized
    fun recordMemberTurn(id: String, characterId: String, roleId: String, text: String, evidenceIds: List<String> = emptyList()) =
        update(id) { current ->
            require(current.status == BoardMeetingStatus.ACTIVE)
            val member = roster.resolve(current.teamId).members.firstOrNull { it.profile.characterId == characterId }
                ?: error("Character is not on this Board.")
            require(member.roles.any { it.roleId == roleId })
            require(current.activeSpeakerId == member.profile.speakerId) {
                "A member turn requires the same member's active TTS playback event."
            }
            require(text.isNotBlank() && text.length <= MAX_TURN_CHARS)
            validateEvidenceIds(evidenceIds)
            current.copy(turns = current.turns + BoardMeetingTurn(
                current.turns.size.toLong() + 1L, BoardTurnKind.MEMBER, characterId,
                member.profile.speakerId, roleId, text, evidenceIds.toList(), System.currentTimeMillis()
            ))
        }

    @Synchronized
    fun endMemberPlayback(id: String, characterId: String) = update(id) { current ->
        require(current.status == BoardMeetingStatus.ACTIVE)
        val member = roster.resolve(current.teamId).members.firstOrNull { it.profile.characterId == characterId }
            ?: error("Character is not on this Board.")
        require(current.activeSpeakerId == member.profile.speakerId)
        current.copy(
            activeSpeakerId = null,
            memberStates = current.participantIds.associateWith { BoardMemberState.LISTENING }
        )
    }

    /** Call only after the TTS engine has stopped the active member's playback. */
    @Synchronized
    fun interruptMemberPlayback(id: String) = update(id) { current ->
        require(current.status == BoardMeetingStatus.ACTIVE && current.activeSpeakerId != null)
        current.copy(
            activeSpeakerId = null,
            memberStates = current.participantIds.associateWith { BoardMemberState.LISTENING }
        )
    }

    @Synchronized
    fun recordOwnerTurn(id: String, text: String) = update(id) { current ->
        require(current.status == BoardMeetingStatus.ACTIVE && current.activeSpeakerId == null)
        require(text.isNotBlank() && text.length <= MAX_TURN_CHARS)
        current.copy(
            turns = current.turns + BoardMeetingTurn(
                current.turns.size.toLong() + 1L, BoardTurnKind.OWNER, "owner",
                OWNER_SPEAKER_ID, null, text, emptyList(), System.currentTimeMillis()
            ),
            memberStates = current.participantIds.associateWith { BoardMemberState.LISTENING }
        )
    }

    /** Persists worker output before speech; only a real TTS event may mark SPEAKING. */
    @Synchronized
    fun recordWorkerResult(id: String, characterId: String, result: AgentWorkerResult): BoardMeetingSession =
        recordWorkerResults(id, characterId, listOf(result))

    /** Commits a multi-skill result batch for one member atomically. */
    @Synchronized
    fun recordWorkerResults(
        id: String,
        characterId: String,
        results: List<AgentWorkerResult>
    ): BoardMeetingSession = update(id) { current ->
        require(current.status == BoardMeetingStatus.ACTIVE)
        require(current.activeSpeakerId == null) { "Wait for the current speaker before recording worker results." }
        require(characterId in current.participantIds)
        require(results.isNotEmpty() && results.size <= 8) { "A member result batch must contain one to eight skills." }
        require(results.map { it.taskId }.distinct().size == results.size)
        require(results.map { it.roleId }.distinct().size == results.size)

        val member = roster.resolve(current.teamId).members.firstOrNull { it.profile.characterId == characterId }
            ?: error("Worker result character is not part of the active Board.")
        val newTurns = results.mapIndexed { resultIndex, result ->
            require(result.taskId.matches(Regex("[A-Za-z0-9._-]{1,128}")))
            require(result.output.isNotBlank() && result.output.length <= MAX_TURN_CHARS)
            val role = member.roles.firstOrNull { it.roleId == result.roleId }
                ?: throw IllegalArgumentException("Worker result role is not assigned to this Board member.")

            if (result.adapterId != null) {
                require(result.adapterId == role.adapterId && result.adapterVersion == role.adapterVersion) {
                    "Worker result adapter identity does not match the registered Board assignment."
                }
            }
            val receipt = result.verificationReceipt
            if (result.status == AgentExecutionStatus.SUCCEEDED) {
                require(result.adapterId == role.adapterId && result.adapterVersion == role.adapterVersion)
                require(receipt != null && receipt.taskId == result.taskId &&
                    receipt.roleId == result.roleId &&
                    receipt.adapterId == role.adapterId &&
                    receipt.adapterVersion == role.adapterVersion &&
                    receipt.artifactId.isNotBlank() &&
                    receipt.evidenceReference.isNotBlank() &&
                    SHA256.matches(receipt.artifactSha256) &&
                    SHA256.matches(receipt.inputSha256) &&
                    SHA256.matches(receipt.taskSha256) &&
                    SHA256.matches(receipt.outputSha256)
                ) { "Verified worker result is missing a complete matching execution receipt." }
            } else {
                require(receipt == null) { "An unverified/failed worker result cannot carry a success receipt." }
            }

            BoardMeetingTurn(
                index = current.turns.size.toLong() + resultIndex + 1L,
                kind = BoardTurnKind.MEMBER,
                characterId = characterId,
                speakerId = member.profile.speakerId,
                roleId = result.roleId,
                text = result.output,
                evidenceIds = emptyList(),
                createdAtEpochMillis = System.currentTimeMillis(),
                taskId = result.taskId,
                executionStatus = result.status,
                adapterId = result.adapterId,
                adapterVersion = result.adapterVersion,
                verificationReceipt = receipt
            )
        }
        val aggregateState = when {
            results.any {
                it.status == AgentExecutionStatus.SUCCEEDED ||
                    it.status == AgentExecutionStatus.SUCCEEDED_UNVERIFIED
            } -> BoardMemberState.RESULT_READY
            results.any { it.status == AgentExecutionStatus.BLOCKED } -> BoardMemberState.BLOCKED
            else -> BoardMemberState.FAILED
        }
        current.copy(
            turns = current.turns + newTurns,
            memberStates = current.memberStates + (characterId to aggregateState)
        )
    }

    @Synchronized fun addDecision(id: String, text: String) = addNote(id, text, 0)
    @Synchronized fun addDisagreement(id: String, text: String) = addNote(id, text, 1)
    @Synchronized fun addUnresolvedItem(id: String, text: String) = addNote(id, text, 2)

    @Synchronized
    fun pause(id: String) = update(id) { current ->
        require(current.status == BoardMeetingStatus.ACTIVE)
        current.copy(
            status = BoardMeetingStatus.PAUSED,
            activeSpeakerId = null,
            memberStates = current.participantIds.associateWith { BoardMemberState.PAUSED }
        )
    }

    @Synchronized
    fun resume(id: String) = update(id) { current ->
        require(current.status == BoardMeetingStatus.PAUSED)
        current.copy(
            status = BoardMeetingStatus.ACTIVE,
            memberStates = current.participantIds.associateWith { BoardMemberState.LISTENING }
        )
    }

    @Synchronized
    fun stop(id: String) = update(id) { current ->
        require(current.status in ACTIVE_STATUSES)
        current.copy(
            status = BoardMeetingStatus.STOPPED,
            activeSpeakerId = null,
            memberStates = current.participantIds.associateWith { BoardMemberState.IDLE }
        )
    }

    /**
     * Final minutes are blocked until host-verified source evidence and an
     * independent non-participant Board verifier are wired. A transcript alone
     * must never be promoted to a verified Board decision.
     */
    @Synchronized
    fun finish(id: String, minutes: String): BoardMeetingSession {
        val current = requireNotNull(sessions[id]) { "Board Meeting does not exist." }
        require(current.status == BoardMeetingStatus.ACTIVE || current.status == BoardMeetingStatus.PAUSED)
        require(current.activeSpeakerId == null) { "Stop current speaker playback before finalizing minutes." }
        require(minutes.isNotBlank() && minutes.length <= MAX_MINUTES_CHARS)
        throw IllegalStateException(
            "Board finalization is blocked until trusted evidence resolution and independent verifier approval are implemented."
        )
    }

    @Synchronized
    fun get(id: String): BoardMeetingSession? = sessions[id]

    @Synchronized
    fun latestResumable(): BoardMeetingSession? =
        sessions.values.filter { it.status in ACTIVE_STATUSES }.maxByOrNull { it.updatedAtEpochMillis }

    @Synchronized
    fun latestActiveMeeting(): BoardMeetingSession? =
        sessions.values.filter { it.status == BoardMeetingStatus.ACTIVE }
            .maxByOrNull { it.updatedAtEpochMillis }

    private fun addNote(id: String, text: String, kind: Int) = update(id) { current ->
        require(current.status == BoardMeetingStatus.ACTIVE || current.status == BoardMeetingStatus.PAUSED)
        require(text.isNotBlank() && text.length <= MAX_NOTE_CHARS)
        when (kind) {
            0 -> current.copy(decisions = current.decisions + text.trim())
            1 -> current.copy(disagreements = current.disagreements + text.trim())
            else -> current.copy(unresolvedItems = current.unresolvedItems + text.trim())
        }
    }

    private fun update(id: String, transform: (BoardMeetingSession) -> BoardMeetingSession): BoardMeetingSession {
        val current = requireNotNull(sessions[id]) { "Board Meeting not found." }
        val next = transform(current).copy(updatedAtEpochMillis = maxOf(current.createdAtEpochMillis, System.currentTimeMillis()))
        commit(next)
        return next
    }

    private fun commit(session: BoardMeetingSession) {
        check(persistenceFailure == null) { "Board Meeting persistence is unavailable: ${persistenceFailure.orEmpty()}" }
        val previous = sessions[session.id]
        sessions[session.id] = session
        try {
            persistence?.saveAll(sessions.values.toList())
        } catch (failure: Exception) {
            if (previous == null) sessions.remove(session.id) else sessions[session.id] = previous
            persistenceFailure = failure.message ?: failure.javaClass.simpleName
            throw failure
        }
        mutableSessionSnapshots.value = sessions.values.toList()
    }

    private fun validateRestored(session: BoardMeetingSession) {
        require(session.id.matches(Regex("board-[A-Fa-f0-9-]{36}")))
        require(session.topic.isNotBlank() && session.topic.length <= MAX_TOPIC_CHARS)
        val canonical = roster.resolve(session.teamId).members
        require(session.participantIds == canonical.map { it.profile.characterId })
        require(session.agenda.isNotEmpty() && session.agenda.size <= MAX_AGENDA_ITEMS)
        require(session.turns.size <= MAX_TURNS)
        session.turns.forEachIndexed { index, turn ->
            require(turn.index == index.toLong() + 1L && turn.text.isNotBlank() && turn.text.length <= MAX_TURN_CHARS)
            if (turn.kind == BoardTurnKind.OWNER) {
                require(turn.characterId == "owner" && turn.speakerId == OWNER_SPEAKER_ID && turn.roleId == null)
                require(turn.taskId == null && turn.executionStatus == null && turn.adapterId == null &&
                    turn.adapterVersion == null && turn.verificationReceipt == null)
            } else {
                val member = canonical.firstOrNull { it.profile.characterId == turn.characterId }
                require(member != null && turn.speakerId == member.profile.speakerId &&
                    turn.roleId in member.roles.map { it.roleId })
            }
            if (turn.kind == BoardTurnKind.MEMBER && turn.executionStatus != null) {
                val member = canonical.single { it.profile.characterId == turn.characterId }
                val assignment = member.roles.single { it.roleId == turn.roleId }
                require(turn.taskId != null && turn.taskId.matches(Regex("[A-Za-z0-9._-]{1,128}")))
                require(turn.adapterId == null || turn.adapterId == assignment.adapterId)
                require(turn.adapterVersion == null || turn.adapterVersion == assignment.adapterVersion)
                if (turn.executionStatus == AgentExecutionStatus.SUCCEEDED) {
                    val receipt = requireNotNull(turn.verificationReceipt)
                    require(receipt.taskId == turn.taskId && receipt.roleId == turn.roleId &&
                        receipt.adapterId == assignment.adapterId &&
                        receipt.adapterVersion == assignment.adapterVersion &&
                        SHA256.matches(receipt.artifactSha256) &&
                        SHA256.matches(receipt.inputSha256) &&
                        SHA256.matches(receipt.taskSha256) &&
                        SHA256.matches(receipt.outputSha256)
                    )
                } else require(turn.verificationReceipt == null)
            }
            validateEvidenceIds(turn.evidenceIds)
        }
        require(session.memberStates.keys == session.participantIds.toSet())
        require(session.activeSpeakerId == null || canonical.any { it.profile.speakerId == session.activeSpeakerId }) {
            "Persisted Board speaker identity is not part of the canonical roster."
        }
        require(session.decisions.size <= MAX_NOTES && session.disagreements.size <= MAX_NOTES &&
            session.unresolvedItems.size <= MAX_NOTES)
        require(session.minutes == null || session.minutes.length <= MAX_MINUTES_CHARS)
        require(session.createdAtEpochMillis > 0L && session.updatedAtEpochMillis >= session.createdAtEpochMillis)
    }

    private fun validateEvidenceIds(ids: List<String>) {
        require(ids.size <= MAX_EVIDENCE_IDS && ids.distinct().size == ids.size)
        require(ids.all { it.matches(Regex("[A-Za-z0-9_-]{1,64}")) })
    }

    companion object {
        const val OWNER_SPEAKER_ID = "speaker.owner"
        const val MAX_TOPIC_CHARS = 500
        const val MAX_AGENDA_ITEMS = 12
        const val MAX_TURNS = 200
        const val MAX_TURN_CHARS = 6_000
        const val MAX_EVIDENCE_IDS = 12
        const val MAX_NOTE_CHARS = 800
        const val MAX_NOTES = 100
        const val MAX_MINUTES_CHARS = 20_000
        private val SHA256 = Regex("^[a-fA-F0-9]{64}$")
        private val ACTIVE_STATUSES = setOf(BoardMeetingStatus.CREATED, BoardMeetingStatus.ACTIVE, BoardMeetingStatus.PAUSED)
    }
}
