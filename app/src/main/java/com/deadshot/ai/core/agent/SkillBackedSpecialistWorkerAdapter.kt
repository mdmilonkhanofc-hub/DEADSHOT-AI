package com.deadshot.ai.core.agent

import com.deadshot.ai.core.brain.BrainTask
import com.deadshot.ai.core.brain.DataSensitivity
import com.deadshot.ai.core.brain.SkillVerificationReceipt
import com.deadshot.ai.core.skills.SkillRegistry
import com.deadshot.ai.core.skills.SkillReadiness
import com.deadshot.ai.core.mcp.McpToolGateway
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
    private val skills: SkillRegistry,
    private val mcpGateway: McpToolGateway? = null,
    private val readiness: SkillReadiness = SkillReadiness.INTEGRATED_NOT_DEVICE_VERIFIED,
    requiredEngineId: String? = null
) : SpecialistWorkerAdapter {
    override val version: String = "1.0.0-skill-backed"
    override val requiredEngineId: String = requiredEngineId
        ?: AgentRoleCatalog.find(roleId)?.requiredEngines?.firstOrNull()
        ?: error("Unknown specialist role: " + roleId)

    override suspend fun execute(task: AgentTask): AgentWorkerResult {
        require(task.roleId == roleId) { "Specialist role mismatch." }
        require(requiredEngineId in task.scope.allowedEngineIds) {
            "Required engine is outside this task's allowlist."
        }
        require(task.scope.maxOutputChars in 1..32_000)
        if (readiness == SkillReadiness.SPECIFIED_ONLY ||
            readiness == SkillReadiness.ENGINE_INTEGRATION_IN_PROGRESS ||
            readiness == SkillReadiness.DISABLED
        ) {
            return blocked(task, "The mapped skill is not executable at its declared readiness: " + readiness.name)
        }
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
        } else if (roleId == DARK_CODE_ROLE) {
            require(task.scope.allowNetwork) {
                "Dark repository engineering requires an explicit task-scoped GitHub network grant."
            }
            val permittedOrigins = task.scope.allowedOrigins.map { it.lowercase() }.toSet()
            require(permittedOrigins == setOf(GITHUB_API_ORIGIN)) {
                "Dark repository engineering is restricted to the api.github.com origin."
            }
            if (sensitivity == DataSensitivity.PERSONAL) {
                require(task.scope.ownerApprovedDataTransfer) {
                    "Private/personal repository transfer requires explicit owner consent."
                }
            }
        } else if (roleId == MCP_CONNECTOR_ROLE) {
            require(task.scope.allowNetwork) {
                "MCP connector work requires an explicit task-scoped origin allowlist."
            }
            val serverId = MCP_SERVER_ID.find(task.instruction)?.groupValues?.get(1)
                ?: throw IllegalArgumentException("MCP_SERVER_ID is required for the connector agent.")
            val expectedOrigin = requireNotNull(mcpGateway) {
                "The MCP gateway is not available to this specialist worker."
            }.endpointOrigin(serverId)
            val permittedOrigins = task.scope.allowedOrigins.map { it.lowercase() }.toSet()
            require(expectedOrigin in permittedOrigins) {
                "The MCP endpoint host is outside this worker's origin allowlist."
            }
            if (sensitivity == DataSensitivity.PERSONAL) {
                require(task.scope.ownerApprovedDataTransfer) {
                    "Personal-data transfer to MCP requires task-scoped owner consent."
                }
            }
        } else {
            require(!task.scope.allowNetwork) {
                "This local production skill does not require network egress."
            }
        }

        val brainTask = BrainTask(
            id = task.id,
            instruction = task.instruction,
            skillId = skillId,
            sensitivity = sensitivity,
            ownerApproved = task.scope.ownerApprovedAction,
            agentId = task.agentId,
            permissionIds = task.scope.permissionIds,
            ownerApprovedDataTransfer = task.scope.ownerApprovedDataTransfer
        )
        if (skill.requiresOwnerApproval(brainTask) && !task.scope.ownerApprovedAction) {
            return blocked(task, "This specialist action requires a fresh, explicit owner approval.")
        }

        val result = try {
            skill.execute(brainTask).getOrElse { failure ->
                if (failure is CancellationException) throw failure
                return AgentWorkerResult(
                    taskId = task.id,
                    roleId = roleId,
                    status = AgentExecutionStatus.FAILED,
                    output = "Production skill failed: " +
                        (failure.message ?: failure.javaClass.simpleName),
                    adapterId = adapterId,
                    adapterVersion = version,
                    agentId = task.agentId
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
                adapterVersion = version,
                agentId = task.agentId
            )
        }

        val artifactBoundary = if (readiness == SkillReadiness.MODEL_ASSISTED_TEXT_ONLY) {
            "[PERSISTED TEXT/PLANNING ARTIFACT ONLY — NOT RENDERED MEDIA OR DEVICE EXECUTION]\n"
        } else {
            ""
        }
        val output = (artifactBoundary + result).take(task.scope.maxOutputChars)
        val skillReceipt: SkillVerificationReceipt? = try {
            skill.verifyExecution(brainTask, result)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            return AgentWorkerResult(
                taskId = task.id,
                roleId = roleId,
                status = AgentExecutionStatus.FAILED,
                output = "Independent skill verification failed: " +
                    (failure.message ?: failure.javaClass.simpleName),
                adapterId = adapterId,
                adapterVersion = version,
                agentId = task.agentId
            )
        }
        if (skillReceipt != null && !skillReceipt.matches(brainTask, result)) {
            return AgentWorkerResult(
                taskId = task.id,
                roleId = roleId,
                status = AgentExecutionStatus.FAILED,
                output = "Skill verifier returned a stale or mismatched receipt.",
                adapterId = adapterId,
                adapterVersion = version,
                agentId = task.agentId
            )
        }
        val agentReceipt = skillReceipt?.let {
            AgentVerificationReceipt.create(
                task = task,
                adapterId = adapterId,
                adapterVersion = version,
                artifactId = it.artifactId,
                artifactSha256 = it.artifactSha256,
                evidenceReference = it.evidenceReference,
                output = output,
                verifiedAtEpochMillis = it.verifiedAtEpochMillis
            )
        }
        return AgentWorkerResult(
            taskId = task.id,
            roleId = roleId,
            status = if (agentReceipt == null) {
                AgentExecutionStatus.SUCCEEDED_UNVERIFIED
            } else {
                AgentExecutionStatus.SUCCEEDED
            },
            output = output,
            adapterId = adapterId,
            adapterVersion = version,
            agentId = task.agentId,
            claims = emptyList(),
            provenance = listOf(
                "skill:" + skillId,
                "engine:" + requiredEngineId,
                "adapter:" + adapterId
            ) +
                (if (readiness == SkillReadiness.MODEL_ASSISTED_TEXT_ONLY) {
                    listOf("scope:text-artifact-only")
                } else emptyList()) +
                (if (agentReceipt == null) {
                    listOf("verification:missing-independent-receipt")
                } else {
                    listOf("verification:" + skillReceipt?.verifierId)
                }),
            verificationReceipt = agentReceipt
        )
    }

    private fun blocked(task: AgentTask, reason: String) = AgentWorkerResult(
        taskId = task.id,
        roleId = roleId,
        status = AgentExecutionStatus.BLOCKED,
        output = reason,
        adapterId = adapterId,
        adapterVersion = version,
        agentId = task.agentId
    )

    private companion object {
        const val RESEARCH_ROLE = "research_evidence"
        const val MCP_CONNECTOR_ROLE = "mcp_connector"
        const val DARK_CODE_ROLE = "dark_code_engineer"
        const val GITHUB_API_ORIGIN = "api.github.com"
        val MCP_SERVER_ID = Regex("(?im)^MCP_SERVER_ID:\\s*([A-Za-z0-9._-]{3,80})\\s*$")
        const val CROSSREF_ORIGIN = "api.crossref.org"
        const val EUROPE_PMC_ORIGIN = "www.ebi.ac.uk"
    }
}
