package com.deadshot.ai.core.agent

import com.deadshot.ai.core.brain.DataSensitivity
import com.deadshot.ai.core.brain.MasterBrain
import com.deadshot.ai.core.workflow.CommandDrivenResponse
import com.deadshot.ai.core.workflow.CommandDrivenWorkflowExecutor

/**
 * Direct Agent requests retain the Agent's identity while routing ordinary conversation
 * to inference and explicit actions to the bounded workflow host.
 *
 * Conversation is not gated on having an executable skill. Execution is always constrained
 * to the Agent's real SkillRegistry allowlist and cannot bypass Sentinel or owner approval.
 */
class PersonalAgentCommandRouter(
    private val directory: PersonalAgentCatalog.Directory,
    private val workflowExecutor: CommandDrivenWorkflowExecutor,
    private val brain: MasterBrain
) {
    suspend fun handle(
        agentId: String,
        ownerMessage: String,
        priorContext: String = "",
        screenContext: String = ""
    ): CommandDrivenResponse {
        require(ownerMessage.isNotBlank()) { "Agent message cannot be blank." }
        val profile = PersonalAgentCatalog.find(agentId)
            ?: return CommandDrivenResponse("এই Agent ID নিবন্ধিত নয়। কোনো কাজ চালানো হয়নি।")
        val allowedSkillIds = directory.availableBackendSkillIds(profile)
        return when (PersonalAgentRequestClassifier.classify(ownerMessage)) {
            AgentRequestIntent.CONVERSATION -> {
                val prompt = PersonalAgentPromptComposer.conversation(
                    profile = profile,
                    availableSkillIds = allowedSkillIds,
                    priorContext = priorContext,
                    ownerMessage = ownerMessage
                )
                val response = brain.respond(
                    prompt = prompt,
                    sensitivity = DataSensitivity.PERSONAL
                )
                CommandDrivenResponse(text = response.text, execution = null)
            }
            AgentRequestIntent.EXECUTION -> {
                if (allowedSkillIds.isEmpty()) {
                    return CommandDrivenResponse(
                        profile.displayName + " এই কাজের জন্য কোনো registered executable skill adapter পায়নি। " +
                            "Skill/connector setup সম্পূর্ণ না হওয়া পর্যন্ত কোনো execution শুরু করা হয়নি।"
                    )
                }
                val instruction = PersonalAgentPromptComposer.execution(
                    profile = profile,
                    availableSkillIds = allowedSkillIds,
                    priorContext = priorContext,
                    ownerMessage = ownerMessage
                )
                workflowExecutor.handle(
                    ownerCommand = instruction,
                    screenContext = screenContext,
                    sensitivity = DataSensitivity.PERSONAL,
                    allowedSkillIds = allowedSkillIds
                )
            }
        }
    }

    /** Compatibility entry point for older callers; new conversation code uses handle(). */
    suspend fun execute(
        agentId: String,
        ownerCommand: String,
        screenContext: String = ""
    ): CommandDrivenResponse = handle(
        agentId = agentId,
        ownerMessage = ownerCommand,
        screenContext = screenContext
    )
}
