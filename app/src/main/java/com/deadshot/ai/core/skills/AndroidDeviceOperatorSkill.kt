package com.deadshot.ai.core.skills

import com.deadshot.ai.core.brain.BrainTask
import com.deadshot.ai.core.device.DeviceOwnerCommandExecutor
import com.deadshot.ai.core.device.DeviceUiCommandParser
import com.deadshot.ai.core.device.DeviceUiActionType
import kotlinx.coroutines.CancellationException

/**
 * Bounded native Android operator. It forwards only the original owner-authored
 * exact allowlisted phrase to DeviceOwnerCommandExecutor; model-generated wording
 * is never treated as a device command.
 */
class AndroidDeviceOperatorSkill(
    private val profile: ProfessionalSkillProfile,
    private val executor: DeviceOwnerCommandExecutor
) : DeadshotSkill {
    override val id: String = profile.id
    override val displayName: String = profile.displayName

    override fun requiresOwnerApproval(task: BrainTask): Boolean {
        val ownerCommand = OWNER_COMMAND.find(task.instruction)?.groupValues?.get(1)
            ?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim()
            ?: return false
        return DeviceUiCommandParser.parse(ownerCommand)?.type in setOf(
            DeviceUiActionType.DIAL_NUMBER,
            DeviceUiActionType.COMPOSE_SMS
        )
    }

    override suspend fun execute(task: BrainTask): Result<String> = try {
        require(task.skillId == id) { "Task skill ID does not match Android device operator." }
        val ownerCommand = OWNER_COMMAND.find(task.instruction)?.groupValues?.get(1)
            ?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim()
            ?: throw IllegalArgumentException("Original owner-authored command is missing.")
        require(ownerCommand.length <= MAX_OWNER_COMMAND_CHARS) { "Owner command is too large." }

        val result = executor.execute(ownerCommand, ownerApproved = task.ownerApproved)
            ?: throw IllegalArgumentException(
                "No exact allowlisted Android command matched the owner's original text. No device action was performed."
            )
        Result.success(
            buildString {
                appendLine("[ANDROID DEVICE OPERATION]")
                appendLine("Owner command: $ownerCommand")
                appendLine("Accepted by Android: ${result.acceptedByAndroid}")
                appendLine("Verification: ${result.verification.name}")
                result.verificationEvidence?.let { appendLine("Evidence: " + it) }
                appendLine(result.message)
                if (!result.postconditionObserved) {
                    append("The Android request was accepted or returned a non-verified status; do not claim that the requested UI change completed.")
                } else {
                    append("The reported screen content was directly observed; this does not prove an unrelated action or state change.")
                }
            }
        )
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Result.failure(error)
    }

    private companion object {
        const val MAX_OWNER_COMMAND_CHARS = 500
        val OWNER_COMMAND = Regex("(?is)OWNER COMMAND CONTEXT.*?:\\s*(.*?)\\s*SPECIALIST TASK:")
    }
}
