package com.deadshot.ai.core.agent

import com.deadshot.ai.core.brain.DataSensitivity
import com.deadshot.ai.core.brain.MasterBrain
import com.deadshot.ai.core.brain.ProviderMode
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
        val profile = directory.findAgent(agentId)
            ?: return CommandDrivenResponse("এই Agent ID নিবন্ধিত নয় অথবা Active নয়। কোনো কাজ চালানো হয়নি.")
        val allowedSkillIds = directory.availableBackendSkillIds(profile)
        return when (PersonalAgentRequestClassifier.classify(ownerMessage)) {
            AgentRequestIntent.CONVERSATION -> {
                val prompt = PersonalAgentPromptComposer.conversation(
                    profile = profile,
                    availableSkillIds = allowedSkillIds,
                    priorContext = priorContext,
                    ownerMessage = ownerMessage
                )
                // Private Agent memory is used only with a local model.
                val localResponse = brain.respond(
                    prompt = prompt,
                    sensitivity = DataSensitivity.PERSONAL,
                    providerMode = ProviderMode.LOCAL_ONLY
                )
                val response = if (localResponse.failureReason == null) {
                    localResponse
                } else {
                    // Cloud-safe fallback contains the current owner turn and role only, never prior Agent memory.
                    val cloudSafePrompt = PersonalAgentPromptComposer.conversation(
                        profile = profile,
                        availableSkillIds = allowedSkillIds,
                        priorContext = "",
                        ownerMessage = ownerMessage
                    )
                    brain.respond(
                        prompt = cloudSafePrompt,
                        sensitivity = DataSensitivity.PERSONAL,
                        providerMode = ProviderMode.AUTO
                    ).let { fallback ->
                        if (fallback.failureReason == null) fallback else localResponse
                    }
                }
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

    fun profile(agentId: String): PersonalAgentProfile? = directory.findAgent(agentId)
    fun allProfiles(): List<PersonalAgentProfile> = directory.allAgents()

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
