package com.deadshot.ai.core.skills

import com.deadshot.ai.core.brain.BrainTask
import com.deadshot.ai.core.character.CharacterRegistry
import com.deadshot.ai.core.character.DebateRuntime
import com.deadshot.ai.core.character.DebateState
import com.deadshot.ai.core.character.DebateTurn
import kotlinx.coroutines.CancellationException

/** Real command adapter for creating, extending, pausing and stopping Debate sessions. */
class DebateExecutionSkill(
    private val profile: ProfessionalSkillProfile,
    private val characters: CharacterRegistry,
    private val runtime: DebateRuntime
) : DeadshotSkill {
    override val id: String = profile.id
    override val displayName: String = profile.displayName

    override suspend fun execute(task: BrainTask): Result<String> = try {
        require(task.skillId == id) { "Task skill ID does not match the Debate runtime." }
        require(task.instruction.isNotBlank() && task.instruction.length <= MAX_INSTRUCTION_CHARS) {
            "Debate instruction is empty or too large."
        }

        val action = ACTION.find(task.instruction)?.groupValues?.get(1)?.uppercase() ?: "RUN"
        val sessionId = SESSION_ID.find(task.instruction)?.groupValues?.get(1)
        when (action) {
            "VERIFY" -> {
                val id = requireNotNull(sessionId) { "DEBATE_SESSION_ID is required for independent verification." }
                val session = runtime.verifyIndependently(id)
                Result.success(
                    renderSession(session.id, session.topic, session.state, session.turns) +
                        "\nIndependent verifier: ${session.verifierId ?: "not run"}" +
                        "\nVerifier evidence IDs: ${session.verifierEvidenceIds.joinToString(",")}" +
                        "\nVerifier summary: ${session.verifierSummary ?: "No verified conclusion."}"
                )
            }
            "PAUSE" -> {
                val id = requireNotNull(sessionId) { "DEBATE_SESSION_ID is required to pause a session." }
                val session = runtime.pause(id)
                Result.success(renderSession(session.id, session.topic, session.state, session.turns))
            }
            "RESUME" -> {
                val id = requireNotNull(sessionId) { "DEBATE_SESSION_ID is required to resume a session." }
                val session = runtime.resume(id)
                Result.success(renderSession(session.id, session.topic, session.state, session.turns))
            }
            "STOP" -> {
                val id = requireNotNull(sessionId) { "DEBATE_SESSION_ID is required to stop a session." }
                val session = runtime.stop(id)
                Result.success(renderSession(session.id, session.topic, session.state, session.turns))
            }
            "RUN" -> {
                val participants = resolveParticipants(task.instruction)
                val evidenceIds = resolveEvidenceIds(task.instruction)
                val rounds = ROUNDS.find(task.instruction)?.groupValues?.get(1)?.toIntOrNull()
                    ?.coerceIn(1, MAX_ROUNDS_PER_COMMAND) ?: DEFAULT_ROUNDS
                val session = if (sessionId != null) {
                    val current = requireNotNull(runtime.state.value.session?.takeIf { it.id == sessionId }) {
                        "Debate session is not active in this process. Start a new Debate session."
                    }
                    require(current.state == DebateState.OPEN) { "Debate session is not open." }
                    require(evidenceIds.isEmpty() || evidenceIds == current.availableEvidenceIds) {
                        "Evidence IDs cannot be changed while extending an active Debate session."
                    }
                    current
                } else {
                    val topic = extractTopic(task.instruction)
                    runtime.start(topic, participants, evidenceIds)
                }
                val updated = runtime.runRounds(session.id, rounds)
                Result.success(
                    renderSession(updated.id, updated.topic, updated.state, updated.turns) +
                        "\nRounds executed in this command: $rounds" +
                        "\nThe session has no total round cap; request more rounds using the same session ID." +
                        "\nThe debate is not considered converged until independent host-verified evidence is recorded."
                )
            }
            else -> throw IllegalArgumentException("Unsupported DEBATE_ACTION. Use RUN, VERIFY, PAUSE, RESUME or STOP.")
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Result.failure(error)
    }

    private fun resolveEvidenceIds(instruction: String): List<String> {
        val raw = EVIDENCE_IDS.find(instruction)?.groupValues?.get(1)?.trim().orEmpty()
        if (raw.isBlank()) return emptyList()
        val ids = raw.split(',').map(String::trim)
        require(ids.size in 1..com.deadshot.ai.core.character.DebateSessionController.MAX_EVIDENCE_IDS) {
            "Attach between 1 and ${com.deadshot.ai.core.character.DebateSessionController.MAX_EVIDENCE_IDS} verified evidence IDs."
        }
        require(ids.distinct().size == ids.size && ids.all { EVIDENCE_ID.matches(it) }) {
            "Debate evidence IDs are invalid or duplicated."
        }
        return ids
    }

    private fun resolveParticipants(instruction: String): List<String> {
        val raw = PARTICIPANTS.find(instruction)?.groupValues?.get(1)?.trim()
        if (raw.isNullOrBlank()) return DEFAULT_PARTICIPANTS
        if (raw.equals("all", ignoreCase = true)) {
            return characters.all().map { it.characterId }
                .filter { it != com.deadshot.ai.core.character.DebateSessionController.VERIFIER_ID }
        }
        val ids = raw.split(',', ';').map(String::trim).filter(String::isNotBlank).distinct()
        require(ids.size in 2..com.deadshot.ai.core.character.DebateSessionController.MAX_PARTICIPANTS) {
            "A Debate requires 2 to 12 distinct registered characters."
        }
        require(ids.all { characters.find(it) != null }) {
            "A requested Debate participant is not in the registered character catalogue."
        }
        return ids
    }

    private fun extractTopic(instruction: String): String {
        val explicit = TOPIC.find(instruction)?.groupValues?.getOrNull(1)?.trim()
            ?.takeIf { it.isNotBlank() }
        if (explicit != null) return explicit.take(MAX_TOPIC_CHARS)

        val ownerCommand = OWNER_COMMAND.find(instruction)?.groupValues?.getOrNull(1)
            ?.lineSequence()
            ?.firstOrNull { it.isNotBlank() }
            ?.trim()
            .orEmpty()
        val extracted = ownerCommand
            .replace(Regex("(?i)^.*?\\bdebate\\s+(?:about|on)\\s+"), "")
            .replace(Regex("বিতর্ক\\s*(?:করো|শুরু করো|আয়োজন করো)?\\s*"), "")
            .trim()
        require(extracted.length >= 4) {
            "Provide DEBATE_TOPIC or a clear debate topic in the original owner command."
        }
        return extracted.take(MAX_TOPIC_CHARS)
    }

    private fun renderSession(
        id: String,
        topic: String,
        state: DebateState,
        turns: List<DebateTurn>
    ): String = buildString {
        appendLine("[REAL MULTI-CHARACTER DEBATE SESSION]")
        appendLine("Session ID: $id")
        appendLine("Topic: $topic")
        appendLine("State: $state")
        appendLine("Participants: " + turns.map { it.characterId }.distinct().joinToString(", ").ifBlank { "No turns yet" })
        appendLine("Total turns: ${turns.size}")
        turns.takeLast(MAX_RETURNED_TURNS).forEach { turn ->
            appendLine()
            appendLine("ROUND ${turn.round} · ${turn.characterId} · ${turn.speakerId}")
            appendLine(turn.statement)
            appendLine(if (turn.evidenceIds.isEmpty()) "Evidence: not attached; this contribution is not independently verified." else "Evidence IDs: ${turn.evidenceIds.joinToString(",")}")
        }
    }

    private companion object {
        const val DEFAULT_ROUNDS = 1
        const val MAX_ROUNDS_PER_COMMAND = 20
        const val MAX_INSTRUCTION_CHARS = 12_000
        const val MAX_TOPIC_CHARS = 500
        const val MAX_RETURNED_TURNS = 24
        val DEFAULT_PARTICIPANTS = listOf("normal", "dark")
        val ACTION = Regex("(?im)^DEBATE_ACTION:\\s*(RUN|VERIFY|PAUSE|RESUME|STOP)\\s*$")
        val SESSION_ID = Regex("(?im)^DEBATE_SESSION_ID:\\s*(debate-[A-Fa-f0-9-]{20,50})\\s*$")
        val TOPIC = Regex("(?im)^DEBATE_TOPIC:\\s*(.{4,500})$")
        val PARTICIPANTS = Regex("(?im)^DEBATE_PARTICIPANTS:\\s*([A-Za-z0-9._,-]{3,300})$")
        val ROUNDS = Regex("(?im)^DEBATE_ROUNDS:\\s*(\\d{1,2})\\s*$")
        val EVIDENCE_IDS = Regex("(?im)^DEBATE_EVIDENCE_IDS:\\s*([A-Za-z0-9_,-]{1,600})\\s*$")
        val EVIDENCE_ID = Regex("^[A-Za-z0-9_-]{1,64}$")
        val OWNER_COMMAND = Regex("(?is)OWNER COMMAND CONTEXT.*?:\\s*(.*?)\\s*SPECIALIST TASK:")
    }
}
