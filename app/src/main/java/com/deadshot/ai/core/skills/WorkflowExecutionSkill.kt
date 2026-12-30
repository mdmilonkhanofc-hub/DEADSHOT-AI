package com.deadshot.ai.core.skills

import com.deadshot.ai.core.brain.BrainTask
import com.deadshot.ai.core.domain.ActionRiskPolicy
import com.deadshot.ai.core.workflow.WorkflowOrchestrator
import com.deadshot.ai.core.workflow.WorkflowPlanParser
import kotlinx.coroutines.CancellationException

/**
 * Executes a nested, strict dependency plan through the same host workflow engine.
 * To prevent approval bypass, any nested high-risk step is rejected and must be
 * surfaced as a first-class step of the top-level command plan.
 */
class WorkflowExecutionSkill(
    private val profile: ProfessionalSkillProfile,
    private val workflowOrchestrator: WorkflowOrchestrator,
    private val registry: SkillRegistry
) : DeadshotSkill {
    override val id: String = profile.id
    override val displayName: String = profile.displayName

    override suspend fun execute(task: BrainTask): Result<String> = try {
        require(task.skillId == id) { "Task skill ID does not match the workflow execution engine." }
        require(task.instruction.isNotBlank() && task.instruction.length <= MAX_TASK_CHARS)
        val allowed = registry.all().map { it.id }.filter { it != id }.toSet()
        val parsed = WorkflowPlanParser.parse(task.instruction, allowed)
        val plan = parsed.plan ?: throw IllegalArgumentException(
            parsed.warning ?: "A valid nested workflow plan was not supplied. No nested workflow was executed."
        )
        val ownerCommand = OWNER_COMMAND.find(task.instruction)?.groupValues?.get(1).orEmpty().trim()
        val unsafe = plan.steps.firstOrNull { step ->
            ActionRiskPolicy.decision(
                step.actionKind,
                step.skillId + "\n" + step.instruction + "\n" + ownerCommand
            ).required
        }
        require(unsafe == null) {
            "Nested high-risk step '${unsafe?.id}' is not allowed. Put publishing, payment, delete, account or other sensitive work in the top-level plan so the owner-approval gate can pause and resume it."
        }
        val result = workflowOrchestrator.execute(
            plan = plan,
            sensitivity = task.sensitivity,
            ownerCommandContext = ownerCommand
        )
        Result.success(
            "[NESTED HOST WORKFLOW EXECUTION]\n" +
                result.summary() + "\n" +
                result.steps.joinToString("\n") { step ->
                    "${step.stepId} · ${step.skillId} · ${step.status}: ${step.message.take(MAX_STEP_SUMMARY_CHARS)}"
                }
        )
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Result.failure(error)
    }

    private companion object {
        const val MAX_TASK_CHARS = 24_000
        const val MAX_STEP_SUMMARY_CHARS = 1_000
        val OWNER_COMMAND = Regex("(?is)OWNER COMMAND CONTEXT.*?:\\s*(.*?)\\s*SPECIALIST TASK:")
    }
}
