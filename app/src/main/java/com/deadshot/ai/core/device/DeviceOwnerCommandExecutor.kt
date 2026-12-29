package com.deadshot.ai.core.device

import android.content.Context

data class DeviceOwnerCommandResult(
    val message: String,
    val acceptedByAndroid: Boolean
)

/**
 * Deterministic device command boundary. Only exact owner-authored allowlisted
 * phrases reach Android AccessibilityService. Model output is never parsed here.
 */
class DeviceOwnerCommandExecutor(context: Context) {
    private val appContext = context.applicationContext

    fun execute(ownerAuthoredInput: String): DeviceOwnerCommandResult? {
        val command = DeviceOwnerCommandParser.parse(ownerAuthoredInput) ?: return null
        if (command == DeviceOwnerCommand.INSPECT_SCREEN) {
            // MediaProjection is independent of the optional accessibility operator.
            val liveContext = LiveScreenShareSession.assistantContext()
            if (liveContext.isNotBlank()) {
                return DeviceOwnerCommandResult(liveContext.take(MAX_INSPECT_CHARS), true)
            }
            if (!DeadshotAccessibilityService.isConnected(appContext)) {
                return DeviceOwnerCommandResult(
                    "Live Screen Intelligence is not active. Start the Android-approved screen session to inspect frames, or explicitly enable DEADSHOT Accessibility for foreground text inspection.",
                    false
                )
            }
            val observedText = DeadshotAccessibilityService.inspectVisibleScreenText(appContext).orEmpty()
            return DeviceOwnerCommandResult(
                if (observedText.isBlank()) {
                    "Android did not expose readable text from the current screen."
                } else {
                    observedText.take(MAX_INSPECT_CHARS)
                },
                observedText.isNotBlank()
            )
        }

        if (!DeadshotAccessibilityService.isInstalled(appContext)) {
            return DeviceOwnerCommandResult(
                "Android device control is not configured. Install the DEADSHOT accessibility service in Android Accessibility settings first.",
                false
            )
        }
        if (!DeadshotAccessibilityService.isConnected(appContext)) {
            return DeviceOwnerCommandResult(
                "Android device control is not enabled. Open Android Accessibility settings and explicitly enable DEADSHOT. No action was performed.",
                false
            )
        }

        val action = when (command) {
            DeviceOwnerCommand.BACK -> AccessibilityDiagnosticAction.BACK
            DeviceOwnerCommand.HOME -> AccessibilityDiagnosticAction.HOME
            DeviceOwnerCommand.RECENTS -> AccessibilityDiagnosticAction.RECENTS
            DeviceOwnerCommand.NOTIFICATIONS -> AccessibilityDiagnosticAction.NOTIFICATIONS
            DeviceOwnerCommand.QUICK_SETTINGS -> AccessibilityDiagnosticAction.QUICK_SETTINGS
            DeviceOwnerCommand.INSPECT_SCREEN -> error("Screen inspection is handled above.")
        }
        val accepted = DeadshotAccessibilityService.performDiagnosticAction(appContext, action)
        return DeviceOwnerCommandResult(
            if (accepted) {
                "Android accepted the " + command.name.lowercase() + " navigation request. The resulting screen state has not yet been independently verified."
            } else {
                "Android did not accept the " + command.name.lowercase() + " navigation request."
            },
            accepted
        )
    }

    private companion object {
        const val MAX_INSPECT_CHARS = 6_000
    }
}
