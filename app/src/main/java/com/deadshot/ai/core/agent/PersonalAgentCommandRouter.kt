package com.deadshot.ai.core.agent

import com.deadshot.ai.core.workflow.CommandDrivenResponse
import com.deadshot.ai.core.workflow.CommandDrivenWorkflowExecutor

/**
 * Direct Agent commands bypass a Boardroom, but they do not bypass the Main Brain's
 * planner, Sentinel, approvals, skill readiness checks or postcondition verification.
 */
class PersonalAgentCommandRouter(
    private val directory: PersonalAgentCatalog.Directory,
    private val workflowExecutor: CommandDrivenWorkflowExecutor
) {
    suspend fun execute(
        agentId: String,
        ownerCommand: String,
        screenContext: String = ""
    ): CommandDrivenResponse {
        require(ownerCommand.isNotBlank()) { "Agent command cannot be blank." }
        val profile = PersonalAgentCatalog.find(agentId)
            ?: return CommandDrivenResponse("এই Agent ID নিবন্ধিত নয়। কোনো কাজ চালানো হয়নি।")
        val allowedSkillIds = directory.availableBackendSkillIds(profile)
        if (allowedSkillIds.isEmpty()) {
            return CommandDrivenResponse(
                "${profile.displayName} নির্বাচিত কাজের জন্য কোনো executable skill adapter পায়নি। " +
                    "এই Agent-এর skill setup/connector এখনো সম্পূর্ণ নয়; কোনো কাজ চালানো হয়নি।"
            )
        }
        val directInstruction = buildString {
            appendLine("DIRECT PERSONAL AGENT COMMAND")
            appendLine("Agent: ${profile.displayName} (${profile.id})")
            appendLine("Mode: ${profile.mode.name}")
            appendLine("Domain: ${profile.domain}")
            appendLine("Personality: ${profile.personality}")
            appendLine("Execution boundary: use only the host-provided skill allowlist for this Agent.")
            appendLine("The owner's text below is the requested outcome, not permission to bypass host approval.")
            appendLine("OWNER REQUEST:")
            append(ownerCommand.trim())
        }
        return workflowExecutor.handle(
            ownerCommand = directInstruction,
            screenContext = screenContext,
            allowedSkillIds = allowedSkillIds
        )
    }
}
