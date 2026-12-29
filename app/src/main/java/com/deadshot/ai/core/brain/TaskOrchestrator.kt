package com.deadshot.ai.core.brain

import com.deadshot.ai.core.domain.ActionRiskPolicy
import com.deadshot.ai.core.security.OwnerAutonomyGrantStore
import com.deadshot.ai.core.security.OwnerAutonomyPolicy
import com.deadshot.ai.core.skills.SkillRegistry
import kotlinx.coroutines.CancellationException

/**
 * Fail-closed executor for explicitly proposed tasks.
 * It does not invent permissions or execute unregistered skills.
 */
class TaskOrchestrator(
    private val skills: SkillRegistry,
    private val ownerAutonomyGrantStore: OwnerAutonomyGrantStore? = null
) {
    /**
     * Returns true when the action kind, original instruction or target skill's
     * owner-configured connector policy requires confirmation. Missing skills fail closed.
     */
    fun requiresOwnerApproval(task: BrainTask): Boolean {
        val standingAuthority = runCatching {
            ownerAutonomyGrantStore?.isEnabled() == true
        }.getOrDefault(false)
        return requiresOwnerApproval(task, standingAuthority)
    }

    private fun requiresOwnerApproval(
        task: BrainTask,
        standingAuthority: Boolean
    ): Boolean {
        val skill = skills.find(task.skillId) ?: return true
        val semanticContext = task.skillId + "\\n" + task.instruction

        // Financial operations and unknown actions are never covered by a
        // standing grant. Every other known action can use the owner's grant.
        if (OwnerAutonomyPolicy.isFinancialOperation(task.actionKind, semanticContext) ||
            task.actionKind == com.deadshot.ai.core.domain.ActionKind.UNKNOWN
        ) return true
        if (standingAuthority) return false

        val semanticRisk = ActionRiskPolicy.decision(task.actionKind, semanticContext).required
        val dynamicSkillRisk = runCatching { skill.requiresOwnerApproval(task) }.getOrDefault(true)
        return task.requiresApproval || semanticRisk || dynamicSkillRisk
    }

    suspend fun execute(task: BrainTask, ownerApproved: Boolean = false): BrainTaskResult {
        if (task.id.isBlank()) {
            return BrainTaskResult(task.id, TaskStatus.BLOCKED, "Task ID is empty.")
        }
        if (task.instruction.isBlank()) {
            return BrainTaskResult(task.id, TaskStatus.BLOCKED, "Task instruction is empty.")
        }
        if (task.instruction.length > MAX_INSTRUCTION_CHARS) {
            return BrainTaskResult(task.id, TaskStatus.BLOCKED, "Task instruction exceeds the supported size limit.")
        }

        // Only the encrypted owner-controlled grant can delegate non-payment
        // operations. Model text, planner metadata and remote tool output cannot
        // enable or expand that grant.
        val semanticContext = task.skillId + "\\n" + task.instruction
        val standingAuthority = runCatching {
            ownerAutonomyGrantStore?.isEnabled() == true
        }.getOrDefault(false)
        val delegated = OwnerAutonomyPolicy.mayUseStandingAuthority(
            task.actionKind,
            semanticContext,
            standingAuthority
        )
        val approvalRequired = requiresOwnerApproval(task, standingAuthority)
        if (approvalRequired && !ownerApproved) {
            return BrainTaskResult(task.id, TaskStatus.NEEDS_APPROVAL, "Owner approval is required before execution.")
        }

        val skill = skills.find(task.skillId)
            ?: return BrainTaskResult(task.id, TaskStatus.BLOCKED, "Requested skill is not registered.")

        return try {
            val executionTask = task.copy(ownerApproved = ownerApproved || delegated)
            val output = skill.execute(executionTask).getOrElse { failure ->
                if (failure is CancellationException) throw failure
                return BrainTaskResult(
                    task.id,
                    TaskStatus.FAILED,
                    failure.message ?: "Skill execution failed."
                )
            }

            // Adapter execution and independent postcondition verification are separate gates.
            // Existing adapters without a real verifier remain usable but never become VERIFIED.
            val receipt = skill.verifyExecution(executionTask, output)
            when {
                receipt == null -> BrainTaskResult(
                    task.id,
                    TaskStatus.SUCCEEDED_UNVERIFIED,
                    "Skill execution returned output, but no independent artifact/postcondition verifier is registered.",
                    output = output
                )
                !receipt.matches(executionTask, output) -> BrainTaskResult(
                    task.id,
                    TaskStatus.FAILED,
                    "Independent verifier returned a missing, stale or task/output-mismatched evidence receipt.",
                    output = output
                )
                else -> BrainTaskResult(
                    task.id,
                    TaskStatus.SUCCEEDED,
                    "Skill execution and independent verification both passed.",
                    output = output,
                    verificationReceipt = receipt
                )
            }
        } catch (cancelled: CancellationException) {
            // Cancellation must stop the task rather than become an ordinary task failure.
            throw cancelled
        } catch (error: Exception) {
            BrainTaskResult(task.id, TaskStatus.FAILED, error.message ?: "Unexpected skill error.")
        }
    }

    private companion object {
        const val MAX_INSTRUCTION_CHARS = 16_000
    }
}
