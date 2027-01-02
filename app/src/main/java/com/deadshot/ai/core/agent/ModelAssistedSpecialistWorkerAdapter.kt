package com.deadshot.ai.core.agent

import com.deadshot.ai.core.brain.DataSensitivity
import com.deadshot.ai.core.brain.MasterBrain
import com.deadshot.ai.core.brain.ModelRequest
import com.deadshot.ai.core.brain.ProviderMode
import com.deadshot.ai.core.brain.ModelResponse
import kotlinx.coroutines.CancellationException
import java.net.URI

/**
 * Bounded specialist adapter for roles whose concrete production engine is not present yet.
 * It produces text only, never claims an artifact, never performs a side effect and never
 * signs off a QA/licensing gate. Production skills must replace this adapter with a real engine.
 */
class ModelAssistedSpecialistWorkerAdapter(
    override val roleId: String,
    override val adapterId: String,
    private val brain: MasterBrain
) : SpecialistWorkerAdapter {
    override val version: String = "1.0.0-text-only"
    override val requiredEngineId: String =
        AgentRoleCatalog.find(roleId)?.requiredEngines?.firstOrNull()
            ?: error("Unknown specialist role: " + roleId)

    override suspend fun execute(task: AgentTask): AgentWorkerResult {
        require(task.roleId == roleId) { "Specialist role mismatch." }
        require(requiredEngineId in task.scope.allowedEngineIds) { "Required engine is outside the task allowlist." }

        val sensitivity = when (task.scope.dataClass) {
            AgentDataClass.PUBLIC -> DataSensitivity.PUBLIC
            AgentDataClass.PERSONAL -> DataSensitivity.PERSONAL
            AgentDataClass.CONFIDENTIAL, AgentDataClass.HIGHLY_CONFIDENTIAL -> DataSensitivity.CONFIDENTIAL
        }
        val permittedProviderOrigins = task.scope.allowedOrigins
            .mapNotNull(::normalizeHttpsOriginHost)
            .toSet()
        val requiresTransferApproval =
            sensitivity != DataSensitivity.PUBLIC && !task.scope.ownerApprovedDataTransfer
        val providerMode = when {
            !task.scope.allowNetwork -> ProviderMode.LOCAL_ONLY
            requiresTransferApproval -> ProviderMode.LOCAL_ONLY
            permittedProviderOrigins.isEmpty() -> ProviderMode.LOCAL_ONLY
            else -> ProviderMode.AUTO
        }
        val request = ModelRequest(
            prompt = buildString {
                appendLine("SPECIALIST ROLE: " + AgentRoleCatalog.find(roleId)!!.displayName)
                appendLine("This is a text/planning adapter only. Do not claim to render files, execute tools, publish content, inspect accounts, or pass external QA.")
                appendLine("TASK:")
                append(task.instruction)
            },
            sensitivity = sensitivity,
            providerMode = providerMode,
            allowedProviderOrigins = permittedProviderOrigins
        )
        val response: ModelResponse = brain.generate(request).getOrElse { failure ->
            if (failure is CancellationException) throw failure
            return AgentWorkerResult(
                taskId = task.id,
                roleId = roleId,
                status = AgentExecutionStatus.FAILED,
                output = "Text-only specialist model unavailable: " + (failure.message ?: failure.javaClass.simpleName),
                adapterId = adapterId,
                adapterVersion = version,
                agentId = task.agentId
            )
        }
        return AgentWorkerResult(
            taskId = task.id,
            roleId = roleId,
            status = AgentExecutionStatus.SUCCEEDED_UNVERIFIED,
            output = "TEXT-ONLY SPECIALIST OUTPUT — no production artifact, external action or independent QA was executed.\n\n" + response.text.take(task.scope.maxOutputChars),
            adapterId = adapterId,
            adapterVersion = version,
            agentId = task.agentId,
            claims = emptyList(),
            provenance = listOf("model-provider:" + response.providerId, "adapter:" + adapterId)
        )
    }

    private fun normalizeHttpsOriginHost(raw: String): String? = runCatching {
        val value = raw.trim()
        require(value.isNotBlank())
        val candidate = if (value.contains("://")) value else "https://$value"
        val uri = URI(candidate)
        require(uri.scheme.equals("https", ignoreCase = true))
        require(!uri.host.isNullOrBlank() && uri.userInfo == null)
        require(uri.port == -1 || uri.port == 443)
        require(uri.rawPath.isNullOrEmpty() || uri.rawPath == "/")
        require(uri.query == null && uri.fragment == null)
        uri.host.lowercase().trimEnd('.')
    }.getOrNull()
}
