package com.deadshot.ai.core.agent

import com.deadshot.ai.core.brain.DataSensitivity
import com.deadshot.ai.core.brain.MasterBrain
import com.deadshot.ai.core.brain.ModelRequest
import com.deadshot.ai.core.brain.ProviderMode
import com.deadshot.ai.core.brain.ModelResponse
import kotlinx.coroutines.CancellationException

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
        val providerMode = when {
            sensitivity == DataSensitivity.CONFIDENTIAL -> ProviderMode.LOCAL_ONLY
            !task.scope.allowNetwork -> ProviderMode.LOCAL_ONLY
            sensitivity == DataSensitivity.PERSONAL && !task.scope.ownerApprovedDataTransfer ->
                ProviderMode.LOCAL_ONLY
            task.scope.allowedOrigins.none {
                it.equals("openrouter.ai", true) || it.equals("api.openrouter.ai", true)
            } -> ProviderMode.LOCAL_ONLY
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
            providerMode = providerMode
        )
        val response: ModelResponse = brain.generate(request).getOrElse { failure ->
            if (failure is CancellationException) throw failure
            return AgentWorkerResult(
                taskId = task.id,
                roleId = roleId,
                status = AgentExecutionStatus.FAILED,
                output = "Text-only specialist model unavailable: " + (failure.message ?: failure.javaClass.simpleName),
                adapterId = adapterId,
                adapterVersion = version
            )
        }
        return AgentWorkerResult(
            taskId = task.id,
            roleId = roleId,
            status = AgentExecutionStatus.SUCCEEDED_UNVERIFIED,
            output = "TEXT-ONLY SPECIALIST OUTPUT — no production artifact, external action or independent QA was executed.\n\n" + response.text.take(task.scope.maxOutputChars),
            adapterId = adapterId,
            adapterVersion = version,
            claims = emptyList(),
            provenance = listOf("model-provider:" + response.providerId, "adapter:" + adapterId)
        )
    }
}
