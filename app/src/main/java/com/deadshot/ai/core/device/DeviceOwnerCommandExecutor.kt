package com.deadshot.ai.core.device

import android.content.Context
import android.net.Uri
import android.content.Intent
import android.content.pm.PackageManager

enum class DeviceOwnerActionVerification {
    NOT_ACCEPTED,
    ACCEPTED_UNVERIFIED,
    POSTCONDITION_OBSERVED
}

data class DeviceOwnerCommandResult(
    val message: String,
    val acceptedByAndroid: Boolean,
    val verification: DeviceOwnerActionVerification = if (acceptedByAndroid) {
        DeviceOwnerActionVerification.ACCEPTED_UNVERIFIED
    } else {
        DeviceOwnerActionVerification.NOT_ACCEPTED
    },
    val verificationEvidence: String? = null
) {
    init {
        require(acceptedByAndroid || verification == DeviceOwnerActionVerification.NOT_ACCEPTED) {
            "An Android action that was not accepted cannot have a verified postcondition."
        }
        require(
            verification != DeviceOwnerActionVerification.POSTCONDITION_OBSERVED ||
                (!verificationEvidence.isNullOrBlank() && acceptedByAndroid)
        ) {
            "A postcondition observation requires accepted execution and explicit evidence."
        }
    }

    val postconditionObserved: Boolean
        get() = verification == DeviceOwnerActionVerification.POSTCONDITION_OBSERVED
}

/**
 * Deterministic device command boundary. Only exact owner-authored allowlisted
 * phrases reach Android AccessibilityService. Model output is never parsed here.
 */
class DeviceOwnerCommandExecutor(context: Context) {
    private val appContext = context.applicationContext

    fun execute(
        ownerAuthoredInput: String,
        ownerApproved: Boolean = false
    ): DeviceOwnerCommandResult? {
        val command = DeviceOwnerCommandParser.parse(ownerAuthoredInput)
        if (command == null) {
            val uiAction = DeviceUiCommandParser.parse(ownerAuthoredInput) ?: return null
            return when (uiAction.type) {
                DeviceUiActionType.OPEN_APP -> launchApp(uiAction.target.orEmpty())
                DeviceUiActionType.DIAL_NUMBER ->
                    openDialer(uiAction.target.orEmpty(), ownerApproved)
                DeviceUiActionType.COMPOSE_SMS ->
                    openSmsComposer(uiAction.target.orEmpty(), uiAction.value.orEmpty(), ownerApproved)
                DeviceUiActionType.TAP_EXACT_TEXT -> {
                    val result = DeadshotAccessibilityService.tapExactText(
                        appContext,
                        uiAction.target.orEmpty(),
                        ownerApproved
                    )
                    if (!result.accepted && result.message.contains("requires the workflow's explicit owner-approval step")) {
                        null // Let the command planner create the payload-bound approval request.
                    } else DeviceOwnerCommandResult(result.message, result.accepted)
                }
                DeviceUiActionType.TYPE_IN_FIELD -> {
                    val result = DeadshotAccessibilityService.setTextInExactField(
                        appContext,
                        uiAction.target.orEmpty(),
                        uiAction.value.orEmpty(),
                        ownerApproved
                    )
                    if (!result.accepted && result.message.contains("requires the workflow's explicit owner-approval step")) {
                        null
                    } else DeviceOwnerCommandResult(result.message, result.accepted)
                }
                DeviceUiActionType.SCROLL_UP, DeviceUiActionType.SCROLL_DOWN -> {
                    val result = DeadshotAccessibilityService.scroll(
                        appContext,
                        down = uiAction.type == DeviceUiActionType.SCROLL_DOWN
                    )
                    DeviceOwnerCommandResult(result.message, result.accepted)
                }
            }
        }
        if (command == DeviceOwnerCommand.INSPECT_SCREEN) {
            // MediaProjection is independent of the optional accessibility operator.
            val liveContext = LiveScreenShareSession.assistantContext()
            if (liveContext.isNotBlank()) {
                return DeviceOwnerCommandResult(
                    message = liveContext.take(MAX_INSPECT_CHARS),
                    acceptedByAndroid = true,
                    verification = DeviceOwnerActionVerification.POSTCONDITION_OBSERVED,
                    verificationEvidence = "Active MediaProjection frame/text snapshot was observed."
                )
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
                observedText.isNotBlank(),
                verification = if (observedText.isNotBlank()) {
                    DeviceOwnerActionVerification.POSTCONDITION_OBSERVED
                } else {
                    DeviceOwnerActionVerification.NOT_ACCEPTED
                },
                verificationEvidence = observedText.takeIf { it.isNotBlank() }
                    ?.let { "Accessibility root-node text snapshot was observed." }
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

    private fun openDialer(number: String, ownerApproved: Boolean): DeviceOwnerCommandResult {
        if (!ownerApproved) {
            return DeviceOwnerCommandResult(
                "Opening the phone dialer requires approval of the exact recipient number. No action was performed.",
                false
            )
        }
        val intent = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return launchOwnerApprovedComposer(intent, "dialer", "Android opened the phone dialer. No call was placed.")
    }

    private fun openSmsComposer(
        number: String,
        message: String,
        ownerApproved: Boolean
    ): DeviceOwnerCommandResult {
        if (!ownerApproved) {
            return DeviceOwnerCommandResult(
                "Opening the SMS composer requires approval of the exact recipient and message. No action was performed.",
                false
            )
        }
        if (message.isBlank() || message.length > 500) {
            return DeviceOwnerCommandResult("The SMS message is empty or too long.", false)
        }
        val intent = Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null))
            .putExtra("sms_body", message)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return launchOwnerApprovedComposer(intent, "SMS composer", "Android opened the SMS composer. No message was sent.")
    }

    private fun launchOwnerApprovedComposer(
        intent: Intent,
        actionLabel: String,
        successMessage: String
    ): DeviceOwnerCommandResult {
        // Avoid pre-querying installed packages: Android 11 package-visibility
        // filtering can hide a valid default handler. startActivity is the authoritative
        // OS boundary; ActivityNotFoundException is reported without falling back to
        // a direct call/SMS permission.
        return runCatching {
            appContext.startActivity(intent)
            DeviceOwnerCommandResult(successMessage, true)
        }.getOrElse { failure ->
            DeviceOwnerCommandResult(
                "Android could not open the $actionLabel: " + (failure.message ?: failure.javaClass.simpleName),
                false
            )
        }
    }

    private fun launchApp(ownerRequestedLabel: String): DeviceOwnerCommandResult {
        val query = ownerRequestedLabel.trim()
        if (query.isBlank() || query.length > 100) {
            return DeviceOwnerCommandResult("App name is empty or too long.", false)
        }
        val packageManager = appContext.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val candidates = runCatching {
            packageManager.queryIntentActivities(launcherIntent, PackageManager.MATCH_DEFAULT_ONLY)
        }.getOrDefault(emptyList())
        val matches = candidates.mapNotNull { item ->
            val info = item.activityInfo ?: return@mapNotNull null
            val label = runCatching { item.loadLabel(packageManager).toString().trim() }
                .getOrDefault("")
            if (label.equals(query, ignoreCase = true) ||
                info.packageName.equals(query, ignoreCase = true)
            ) info.packageName to label else null
        }.distinctBy { it.first }
        if (matches.isEmpty()) {
            return DeviceOwnerCommandResult(
                "No installed launcher app matches the exact name '" + query + "'. No app was opened.",
                false
            )
        }
        if (matches.size != 1) {
            return DeviceOwnerCommandResult(
                "More than one installed app matches '" + query + "'. Specify the exact app name or package.",
                false
            )
        }
        val (packageName, label) = matches.single()
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
            ?: return DeviceOwnerCommandResult("Android did not expose a launcher intent for " + label + ".", false)
        return runCatching {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(launchIntent)
            DeviceOwnerCommandResult(
                "Android accepted the launcher request for " + label + ". The app's resulting state has not been verified.",
                true
            )
        }.getOrElse {
            DeviceOwnerCommandResult(
                "Android did not launch " + label + ": " + (it.message ?: it.javaClass.simpleName),
                false
            )
        }
    }

    private companion object {
        const val MAX_INSPECT_CHARS = 6_000
    }
}
