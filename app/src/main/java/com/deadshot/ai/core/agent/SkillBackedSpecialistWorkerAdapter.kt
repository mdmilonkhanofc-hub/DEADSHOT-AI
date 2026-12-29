package com.deadshot.ai.core.agent

import com.deadshot.ai.core.brain.BrainTask
import com.deadshot.ai.core.brain.DataSensitivity
import com.deadshot.ai.core.skills.SkillRegistry
import kotlinx.coroutines.CancellationException

/**
 * Routes a specialist role to a concrete registered production skill.
 *
 * It preserves the mission's data class and checks the role's required engine
 * allowlist. Public research is the only wired role permitted network egress,
 * and it requires both scholarly provider origins explicitly in the task scope.
 */
class SkillBackedSpecialistWorkerAdapter(
    override val roleId: String,
    override val adapterId: String,
    private val skillId: String,
    private val skills: SkillRegistry
) : SpecialistWorkerAdapter {
    override val version: String = "1.0.0-skill-backed"
    override val requiredEngineId: String =
        AgentRoleCatalog.find(roleId)?.requiredEngines?.firstOrNull()
            ?: error("Unknown specialist role: " + roleId)

    override suspend fun execute(task: AgentTask): AgentWorkerResult {
        require(task.roleId == roleId) { "Specialist role mismatch." }
        require(requiredEngineId in task.scope.allowedEngineIds) {
            "Required engine is outside this task's allowlist."
        }
        require(task.scope.maxOutputChars in 1..32_000)
        val skill = skills.find(skillId)
            ?: return blocked(task, "The production skill is not registered: " + skillId)

        val sensitivity = when (task.scope.dataClass) {
            AgentDataClass.PUBLIC -> DataSensitivity.PUBLIC
            AgentDataClass.PERSONAL -> DataSensitivity.PERSONAL
            AgentDataClass.CONFIDENTIAL, AgentDataClass.HIGHLY_CONFIDENTIAL ->
                DataSensitivity.CONFIDENTIAL
        }

        if (roleId == RESEARCH_ROLE) {
            require(sensitivity == DataSensitivity.PUBLIC) {
                "Scholarly research connector accepts public topics only."
            }
            require(task.scope.allowNetwork) {
                "Live scholarly retrieval requires explicit task-scoped network permission."
            }
            val origins = task.scope.allowedOrigins.map { it.lowercase() }.toSet()
            require(CROSSREF_ORIGIN in origins && EUROPE_PMC_ORIGIN in origins) {
                "Scholarly research requires explicit Crossref and Europe PMC origin allowlists."
            }
        } else {
            require(!task.scope.allowNetwork) {
                "This local production skill does not require network egress."
            }
        }

        val result = try {
            skill.execute(
                BrainTask(
                    id = task.id,
                    instruction = task.instruction,
                    skillId = skillId,
                    sensitivity = sensitivity
                )
            ).getOrElse { failure ->
                if (failure is CancellationException) throw failure
                return AgentWorkerResult(
                    taskId = task.id,
                    roleId = roleId,
                    status = AgentExecutionStatus.FAILED,
                    output = "Production skill failed: " +
                        (failure.message ?: failure.javaClass.simpleName),
                    adapterId = adapterId,
                    adapterVersion = version
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            return AgentWorkerResult(
                taskId = task.id,
                roleId = roleId,
                status = AgentExecutionStatus.FAILED,
                output = "Production skill failed: " +
                    (failure.message ?: failure.javaClass.simpleName),
                adapterId = adapterId,
                adapterVersion = version
            )
        }

        return AgentWorkerResult(
            taskId = task.id,
            roleId = roleId,
            status = AgentExecutionStatus.SUCCEEDED,
            output = result.take(task.scope.maxOutputChars),
            adapterId = adapterId,
            adapterVersion = version,
            claims = emptyList(),
            provenance = listOf(
                "skill:" + skillId,
                "engine:" + requiredEngineId,
                "adapter:" + adapterId
            )
        )
    }

    private fun blocked(task: AgentTask, reason: String) = AgentWorkerResult(
        taskId = task.id,
        roleId = roleId,
        status = AgentExecutionStatus.BLOCKED,
        output = reason,
        adapterId = adapterId,
        adapterVersion = version
    )

    private companion object {
        const val RESEARCH_ROLE = "research_evidence"
        const val CROSSREF_ORIGIN = "api.crossref.org"
        const val EUROPE_PMC_ORIGIN = "www.ebi.ac.uk"
    }
}
