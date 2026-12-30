package com.deadshot.ai.core.board

import com.deadshot.ai.core.agent.AgentExecutionStatus
import com.deadshot.ai.core.agent.AgentTask
import com.deadshot.ai.core.agent.AgentTaskScope
import com.deadshot.ai.core.agent.AgentWorkerResult
import com.deadshot.ai.core.agent.AggregatedAgentResults
import com.deadshot.ai.core.agent.IndependentResultAggregator
import com.deadshot.ai.core.agent.SpecialistWorkerOrchestrator
import java.util.UUID

/**
 * A single Board member may own several distinct specialist roles. Each role
 * resolves to one real skill/engine binding and is dispatched as its own task.
 * The existing worker orchestrator enforces concurrency, timeout, scope and
 * output-receipt checks; this class only groups the results under one member.
 */
data class BoardMemberSkillInvocation(
    val roleId: String,
    val instruction: String,
    val scope: AgentTaskScope,
    val timeoutMillis: Long = 30_000L
) {
    init {
        require(roleId.isNotBlank())
        require(instruction.isNotBlank())
        require(timeoutMillis in 100L..300_000L)
    }
}

data class BoardMemberSkillResult(
    val roleId: String,
    val skillId: String,
    val requiredEngineId: String,
    val workerResult: AgentWorkerResult
)

data class BoardMemberSkillReport(
    val teamId: BoardTeamId,
    val memberCharacterId: String,
    val results: List<BoardMemberSkillResult>,
    val aggregation: AggregatedAgentResults,
    val startedAtEpochMillis: Long,
    val completedAtEpochMillis: Long
) {
    val verifiedCount: Int
        get() = results.count {
            it.workerResult.status == AgentExecutionStatus.SUCCEEDED &&
                it.workerResult.verificationReceipt != null
        }

    val unverifiedCount: Int
        get() = results.count { it.workerResult.status == AgentExecutionStatus.SUCCEEDED_UNVERIFIED }

    val blockedCount: Int
        get() = results.count { it.workerResult.status == AgentExecutionStatus.BLOCKED }

    val failedCount: Int
        get() = results.count {
            it.workerResult.status == AgentExecutionStatus.FAILED ||
                it.workerResult.status == AgentExecutionStatus.TIMED_OUT
        }

    /** Human-readable output preserves one status and provenance boundary per skill. */
    fun render(): String = buildString {
        appendLine("BOARD MEMBER SKILL REPORT")
        appendLine("TEAM: ${teamId.name}")
        appendLine("MEMBER: $memberCharacterId")
        appendLine("SKILLS_REQUESTED: ${results.size}")
        appendLine("VERIFIED: $verifiedCount · UNVERIFIED: $unverifiedCount · BLOCKED: $blockedCount · FAILED/TIMED_OUT: $failedCount")
        results.forEach { item ->
            appendLine()
            appendLine("[${item.workerResult.status}] ${item.skillId} · role=${item.roleId} · engine=${item.requiredEngineId}")
            appendLine(item.workerResult.output)
            item.workerResult.verificationReceipt?.let { receipt ->
                appendLine("RECEIPT: ${receipt.artifactId} · sha256=${receipt.artifactSha256}")
            }
        }
        if (aggregation.conflicts.isNotEmpty()) {
            appendLine()
            appendLine("CONFLICTING_CLAIMS: ${aggregation.conflicts.keys.sorted().joinToString()}")
        }
        if (aggregation.unresolvedEvidence.isNotEmpty()) {
            appendLine("CLAIMS_WITHOUT_EVIDENCE: ${aggregation.unresolvedEvidence.size}")
        }
        appendLine()
        append("This is a per-skill execution report, not a correctness verdict or Board Meeting consensus.")
    }
}

/**
 * Runs several assigned skills for one member as a bounded parallel batch.
 * A member cannot borrow another member's roles, widen a task's engine scope,
 * or claim that a model-only result is verified. Results remain individually
 * traceable and are aggregated without erasing conflicts or missing evidence.
 */
class BoardMemberSkillOrchestrator(
    private val roster: BoardRosterResolver,
    private val workers: SpecialistWorkerOrchestrator
) {
    suspend fun execute(
        teamId: BoardTeamId,
        memberCharacterId: String,
        invocations: List<BoardMemberSkillInvocation>
    ): BoardMemberSkillReport {
        require(invocations.isNotEmpty()) { "A Board member mission requires at least one skill." }
        require(invocations.size <= MAX_SKILLS_PER_MEMBER_MISSION) {
            "A Board member mission may dispatch at most $MAX_SKILLS_PER_MEMBER_MISSION skills."
        }
        require(invocations.map { it.roleId }.distinct().size == invocations.size) {
            "A member mission cannot dispatch the same specialist role more than once."
        }

        val member = roster.resolve(teamId).members.firstOrNull {
            it.profile.characterId == memberCharacterId
        } ?: throw IllegalArgumentException("The selected member is not part of this Board team.")
        val assignedRoles = member.roles.associateBy { it.roleId }

        val startedAt = System.currentTimeMillis()
        val taskMetadata = invocations.map { invocation ->
            val assigned = assignedRoles[invocation.roleId]
                ?: throw IllegalArgumentException(
                    "Role ${invocation.roleId} is not assigned to Board member $memberCharacterId."
                )
            require(invocation.scope.allowedEngineIds.contains(assigned.requiredEngineId)) {
                "Task scope does not allow the assigned role's required engine: ${assigned.requiredEngineId}"
            }
            val task = AgentTask(
                id = "board-skill-" + UUID.randomUUID().toString(),
                roleId = assigned.roleId,
                instruction = invocation.instruction,
                scope = invocation.scope.copy(
                    // Narrow, never widen, the invocation to this role's primary engine.
                    allowedEngineIds = setOf(assigned.requiredEngineId)
                ),
                timeoutMillis = invocation.timeoutMillis
            )
            assigned to task
        }

        val workerResults = workers.execute(taskMetadata.map { it.second })
        require(workerResults.size == taskMetadata.size) {
            "Worker orchestrator returned an incomplete member skill batch."
        }
        val resultByTask = workerResults.associateBy { it.taskId }
        require(resultByTask.size == workerResults.size) {
            "Worker orchestrator returned duplicate task results."
        }

        val results = taskMetadata.map { (assignment, task) ->
            val result = requireNotNull(resultByTask[task.id]) {
                "A requested member skill has no worker result: ${assignment.skillId}"
            }
            require(result.roleId == assignment.roleId) {
                "A member skill result was returned for a different role."
            }
            BoardMemberSkillResult(
                roleId = assignment.roleId,
                skillId = assignment.skillId,
                requiredEngineId = assignment.requiredEngineId,
                workerResult = result
            )
        }
        val completedAt = System.currentTimeMillis()
        return BoardMemberSkillReport(
            teamId = teamId,
            memberCharacterId = memberCharacterId,
            results = results,
            aggregation = IndependentResultAggregator.aggregate(workerResults),
            startedAtEpochMillis = startedAt,
            completedAtEpochMillis = maxOf(startedAt, completedAt)
        )
    }

    companion object {
        const val MAX_SKILLS_PER_MEMBER_MISSION = 8
    }
}
