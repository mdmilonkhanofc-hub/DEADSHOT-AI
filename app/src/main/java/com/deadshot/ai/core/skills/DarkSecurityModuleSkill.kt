package com.deadshot.ai.core.skills

import com.deadshot.ai.core.brain.BrainTask
import com.deadshot.ai.core.security.DarkSecurityModuleEngine

/**
 * Bounded offline static/config/log analyzers. Only an explicitly delimited
 * owner-supplied text artifact can be inspected; nothing is executed or sent.
 */
class DarkSecurityModuleSkill : DeadshotSkill {
    override val id: String = "dark_security_modules"
    override val displayName: String = "Dark 19-Module Offline Security Analysis"

    override suspend fun execute(task: BrainTask): Result<String> = runCatching {
        require(task.skillId == id) { "Task skill ID does not match Dark Security Modules." }
        require(task.instruction.length <= MAX_TASK_CHARS) { "Security analysis request exceeds the bounded task size." }
        val capability = CAPABILITY.find(task.instruction)?.groupValues?.get(1)
            ?: throw IllegalArgumentException("Provide CAPABILITY: SECURITY_MODULE or SECURITY_MODULE_BATCH.")
        val marker = "ARTIFACT:\n"
        val markerIndex = task.instruction.indexOf(marker)
        require(markerIndex >= 0) { "Provide the owner-supplied text after an ARTIFACT: line." }
        val artifact = task.instruction.substring(markerIndex + marker.length)
        require(artifact.isNotBlank() && artifact.length <= MAX_ARTIFACT_CHARS) {
            "Artifact must be non-empty and no larger than 64 KiB."
        }
        val rendered = when (capability) {
            "SECURITY_MODULE" -> {
                val moduleId = MODULE_ID.find(task.instruction)?.groupValues?.get(1)
                    ?: throw IllegalArgumentException("A MODULE_ID line is required for a single analyzer.")
                DarkSecurityModuleEngine.render(DarkSecurityModuleEngine.analyze(moduleId, artifact))
            }
            "SECURITY_MODULE_BATCH" -> DarkSecurityModuleEngine.renderBatch(
                DarkSecurityModuleEngine.analyzeAll(artifact)
            )
            else -> error("Unsupported defensive analysis capability.")
        }
        if (rendered.length <= MAX_OUTPUT_CHARS) rendered else {
            rendered.take(MAX_OUTPUT_CHARS) + "\n[OUTPUT TRUNCATED — inspect the original artifact and request one module at a time.]"
        }
    }

    private companion object {
        val CAPABILITY = Regex("(?im)^CAPABILITY:[ \\t]*(SECURITY_MODULE|SECURITY_MODULE_BATCH)[ \\t]*$")
        val MODULE_ID = Regex("(?im)^MODULE_ID:[ \\t]*([a-z0-9-]+)[ \\t]*$")
        const val MAX_TASK_CHARS = 70 * 1024
        const val MAX_ARTIFACT_CHARS = 64 * 1024
        const val MAX_OUTPUT_CHARS = 24_000
    }
}
