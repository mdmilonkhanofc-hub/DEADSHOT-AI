package com.deadshot.ai.core.brain

import com.deadshot.ai.core.security.OwnerAutonomyGrantStore
import com.deadshot.ai.core.security.OwnerAutonomyPolicy
import com.deadshot.ai.core.skills.SkillRegistry
import com.deadshot.ai.core.skills.DynamicSkillExecutionGate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap

/**
 * Fail-closed executor for explicitly proposed tasks.
 * It does not invent permissions or execute unregistered skills.
 */
class TaskOrchestrator(
    private val skills: SkillRegistry,
    private val ownerAutonomyGrantStore: OwnerAutonomyGrantStore? = null,
    private val dynamicSkillGate: DynamicSkillExecutionGate? = null
) {
    private val skillExecutionPermits = Semaphore(MAX_CONCURRENT_SKILL_EXECUTIONS)
    private val skillExecutionLocks = ConcurrentHashMap<String, Mutex>()

    /** Current minimum data scope required by a Dynamic Skill manifest. */
    fun requiredSensitivity(skillId: String): DataSensitivity? =
        dynamicSkillGate?.requiredSensitivity(skillId)

    /**
     * Parallel execution requires an explicit adapter opt-in. Dynamic Skills must also
     * declare the same opt-in in their owner-approved encrypted manifest.
     */
    fun isParallelExecutionSafe(skillId: String): Boolean {
        val skill = skills.find(skillId) ?: return false
        if (!skill.supportsConcurrentExecution) return false
        val gate = dynamicSkillGate ?: return true
        return !gate.isManaged(skillId) || gate.supportsConcurrentExecution(skillId)
    }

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

        // Intrinsic action risk is never downgraded by standing authority.
        // Publishing, messaging, account/security, sharing, permissions, payments,
        // destructive operations and unknown actions retain a fresh per-operation approval.
        val intrinsicApproval = OwnerAutonomyPolicy.requiresOwnerApproval(
            task.actionKind,
            semanticContext,
            standingAuthorityEnabled = standingAuthority
        )
        if (task.requiresApproval || intrinsicApproval) return true

        val manifestApproval = dynamicSkillGate?.requiresOwnerApprovalPerExecution(task.skillId) == true
        if (manifestApproval) return true

        val dynamicSkillRisk = runCatching {
            skill.requiresOwnerApproval(task)
        }.getOrDefault(true)
        if (!dynamicSkillRisk) return false

        // Standing authority may satisfy only an adapter-specific gate for a routine,
        // reversible action. It cannot satisfy task.requiresApproval or intrinsic risk.
        return !OwnerAutonomyPolicy.mayUseStandingAuthority(
            task.actionKind,
            semanticContext,
            standingAuthorityEnabled = standingAuthority
        )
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
        if (dynamicSkillGate?.isManaged(task.skillId) == true &&
            !dynamicSkillGate.isActive(task.skillId)) {
            return BrainTaskResult(
                task.id,
                TaskStatus.BLOCKED,
                "Dynamic Skill is not ACTIVE. Revalidate its host adapter, dependencies, health and owner approval."
            )
        }

        // Dynamic Skill manifests may require a more restrictive data scope than
        // the caller requested. Never allow a task to downgrade that manifest policy.
        val requiredSensitivity = dynamicSkillGate?.requiredSensitivity(task.skillId)
        val effectiveTask = task.copy(
            sensitivity = mostRestrictiveSensitivity(task.sensitivity, requiredSensitivity)
        )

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
        val approvalRequired = requiresOwnerApproval(effectiveTask, standingAuthority)
        if (approvalRequired && !ownerApproved) {
            return BrainTaskResult(
                task.id,
                TaskStatus.NEEDS_APPROVAL,
                "Owner approval is required before execution.",
                sensitivity = effectiveTask.sensitivity
            )
        }

        val skill = skills.find(task.skillId)
            ?: return BrainTaskResult(
                task.id,
                TaskStatus.BLOCKED,
                "Requested skill is not registered.",
                sensitivity = effectiveTask.sensitivity
            )

        val executionTask = effectiveTask.copy(ownerApproved = ownerApproved || delegated)
        val executionInputSha256 = SkillVerificationReceipt.inputSha256(executionTask)
        return try {
            val skillLock = skillExecutionLocks.getOrPut(skill.id) { Mutex() }
            skillLock.withLock {
                skillExecutionPermits.withPermit {
                    val output = skill.execute(executionTask).getOrElse { failure ->
                        if (failure is CancellationException) throw failure
                        throw (failure as? Exception
                            ?: IllegalStateException("Skill execution failed.", failure))
                    }

            // Adapter execution and independent postcondition verification are separate gates.
            // Existing adapters without a real verifier remain usable but never become VERIFIED.
            val receipt = skill.verifyExecution(executionTask, output)
            when {
                receipt == null && dynamicSkillGate?.isManaged(task.skillId) == true -> BrainTaskResult(
                    task.id,
                    TaskStatus.FAILED,
                    "Dynamic Skill did not produce the mandatory independent verification receipt.",
                    output = output,
                    sensitivity = executionTask.sensitivity,
                    executionNonce = executionTask.executionNonce,
                    inputSha256 = executionInputSha256
                )
                receipt == null -> BrainTaskResult(
                    task.id,
                    TaskStatus.SUCCEEDED_UNVERIFIED,
                    "Skill execution returned output, but no independent artifact/postcondition verifier is registered.",
                    output = output,
                    sensitivity = executionTask.sensitivity,
                    executionNonce = executionTask.executionNonce,
                    inputSha256 = executionInputSha256
                )
                !receipt.matches(executionTask, output) -> BrainTaskResult(
                    task.id,
                    TaskStatus.FAILED,
                    "Independent verifier returned a missing, stale or task/output-mismatched evidence receipt.",
                    output = output,
                    sensitivity = executionTask.sensitivity,
                    executionNonce = executionTask.executionNonce,
                    inputSha256 = executionInputSha256
                )
                else -> BrainTaskResult(
                    task.id,
                    TaskStatus.SUCCEEDED,
                    "Skill execution and independent verification both passed.",
                    output = output,
                    verificationReceipt = receipt,
                    sensitivity = executionTask.sensitivity,
                    executionNonce = executionTask.executionNonce,
                    inputSha256 = executionInputSha256
                )
            }
                }
            }
        } catch (cancelled: CancellationException) {
            // Cancellation must stop the task rather than become an ordinary task failure.
            throw cancelled
        } catch (error: Exception) {
            BrainTaskResult(
                task.id,
                TaskStatus.FAILED,
                error.message ?: "Unexpected skill error.",
                sensitivity = executionTask.sensitivity,
                executionNonce = executionTask.executionNonce,
                inputSha256 = executionInputSha256
            )
        }
    }

    private fun mostRestrictiveSensitivity(
        requested: DataSensitivity,
        required: DataSensitivity?
    ): DataSensitivity {
        fun rank(value: DataSensitivity): Int = when (value) {
            DataSensitivity.PUBLIC -> 0
            DataSensitivity.PERSONAL -> 1
            DataSensitivity.CONFIDENTIAL -> 2
        }
        return if (required == null || rank(requested) >= rank(required)) requested else required
    }

    private companion object {
        const val MAX_CONCURRENT_SKILL_EXECUTIONS = 3
        const val MAX_INSTRUCTION_CHARS = 16_000
    }
}
