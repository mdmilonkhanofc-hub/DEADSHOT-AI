package com.deadshot.ai.core.device

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.graphics.Rect
import android.os.Bundle
import com.deadshot.ai.core.domain.ActionKind
import com.deadshot.ai.core.domain.ActionRiskPolicy

/**
 * Owner-enabled bridge for supported, no-root Android accessibility actions.
 * No screen text is collected or persisted in the background. Screen
 * understanding must be explicit, foreground-visible and owner-requested.
 * Android secure windows and protected surfaces remain inaccessible.
 */
enum class AccessibilityDiagnosticAction { BACK, HOME, RECENTS, NOTIFICATIONS, QUICK_SETTINGS }

class DeadshotAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        serviceInfo = serviceInfo.apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            flags = AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            notificationTimeout = 120L
        }
        activeService = this
        serviceConnected = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Intentionally no background screen scraping or event-content logging.
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        if (activeService === this) activeService = null
        serviceConnected = false
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (activeService === this) activeService = null
        serviceConnected = false
        super.onDestroy()
    }

    companion object {
        @Volatile
        private var serviceConnected: Boolean = false

        @Volatile
        private var activeService: DeadshotAccessibilityService? = null

        /**
         * Direct diagnostic actions only. Model-generated text cannot call this
         * method; the Security screen invokes it from an explicit owner tap.
         */
        fun performDiagnosticAction(
            context: Context,
            action: AccessibilityDiagnosticAction
        ): Boolean {
            if (!isConnected(context)) return false
            val service = activeService ?: return false
            val globalAction = when (action) {
                AccessibilityDiagnosticAction.BACK -> AccessibilityService.GLOBAL_ACTION_BACK
                AccessibilityDiagnosticAction.HOME -> AccessibilityService.GLOBAL_ACTION_HOME
                AccessibilityDiagnosticAction.RECENTS -> AccessibilityService.GLOBAL_ACTION_RECENTS
                AccessibilityDiagnosticAction.NOTIFICATIONS -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
                AccessibilityDiagnosticAction.QUICK_SETTINGS -> AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
            }
            return runCatching { service.performGlobalAction(globalAction) }.getOrDefault(false)
        }

 
        /**
         * Reads only accessible text from the current foreground window after an
         * exact owner command. Nothing is logged, saved or uploaded by this service.
         * Password fields are always excluded; secure windows may expose no root.
         */
        fun inspectVisibleScreenText(context: Context): String? {
            if (!isConnected(context)) return null
            val root = runCatching { activeService?.rootInActiveWindow }.getOrNull()
                ?: return "The current window exposes no readable accessibility tree. Secure or protected screens may block access."
            val output = StringBuilder()
            val seen = LinkedHashSet<String>()
            val count = intArrayOf(0)
            try {
                collectVisibleText(root, output, seen, count)
            } finally {
                runCatching { root.recycle() }
            }
            return if (output.isBlank()) {
                "No accessible text was exposed by the current window. This does not mean the screen is empty; secure surfaces, images and canvas-only content may not expose text."
            } else {
                "OWNER-REQUESTED FOREGROUND SCREEN TEXT (local accessibility data; not a screenshot or OCR):\n" +
                    output.toString().take(MAX_SCREEN_TEXT_CHARS)
            }
        }

        private fun collectVisibleText(
            node: AccessibilityNodeInfo,
            output: StringBuilder,
            seen: MutableSet<String>,
            count: IntArray
        ) {
            if (count[0] >= MAX_SCREEN_NODES || output.length >= MAX_SCREEN_TEXT_CHARS) return
            count[0] += 1

            if (!node.isPassword) {
                val text = node.text?.toString()?.trim().orEmpty()
                val description = node.contentDescription?.toString()?.trim().orEmpty()
                listOf(text, description).forEach { value ->
                    if (value.isNotBlank() && value.length <= MAX_NODE_TEXT_CHARS &&
                        seen.add(value) && output.length < MAX_SCREEN_TEXT_CHARS
                    ) {
                        output.appendLine(value)
                    }
                }
            }

            for (index in 0 until node.childCount) {
                if (count[0] >= MAX_SCREEN_NODES || output.length >= MAX_SCREEN_TEXT_CHARS) break
                val child = runCatching { node.getChild(index) }.getOrNull() ?: continue
                try {
                    collectVisibleText(child, output, seen, count)
                } finally {
                    runCatching { child.recycle() }
                }
            }
        }

        private const val MAX_SCREEN_NODES = 180
        private const val MAX_NODE_TEXT_CHARS = 700
        private const val MAX_SCREEN_TEXT_CHARS = 6_000

        /** Result receipt from an explicitly requested foreground UI action. */
        data class AccessibilityActionReceipt(val accepted: Boolean, val message: String)

        /** Tap one uniquely matched, visible text node after an owner-authored command. */
        fun tapExactText(context: Context, targetText: String, ownerApproved: Boolean): AccessibilityActionReceipt {
            if (!isConnected(context)) return AccessibilityActionReceipt(false, "DEADSHOT Accessibility is not enabled.")
            val target = targetText.trim()
            if (target.isBlank() || target.length > MAX_ACTION_LABEL_CHARS) {
                return AccessibilityActionReceipt(false, "The requested visible text label is empty or too long.")
            }
            val service = activeService ?: return AccessibilityActionReceipt(false, "Accessibility service is not live.")
            val root = runCatching { service.rootInActiveWindow }.getOrNull()
                ?: return AccessibilityActionReceipt(false, "The foreground app exposes no accessible UI tree.")
            try {
                val screenText = visibleTextForAction(root)
                val financialContext = target + "\n" + screenText
                if ((ActionRiskPolicy.decision(ActionKind.NAVIGATE_UI, financialContext).required ||
                        ActionRiskPolicy.isFinancialOperation(ActionKind.NAVIGATE_UI, financialContext)) && !ownerApproved) {
                    return AccessibilityActionReceipt(false, "Payment-related UI action withheld. It requires the workflow's explicit owner-approval step.")
                }
                val found = findExactVisibleNodes(root, target, editableOnly = false)
                    .filter { node ->
                        node.isVisibleToUser && !node.isPassword && exactLabelMatch(node, target)
                    }
                val distinct = distinctByBounds(found)
                if (distinct.isEmpty()) {
                    found.forEach { runCatching { it.recycle() } }
                    return AccessibilityActionReceipt(false, "No exact visible text match was found for: " + target)
                }
                if (distinct.size > 1) {
                    found.forEach { runCatching { it.recycle() } }
                    return AccessibilityActionReceipt(false, "More than one visible control matches that label. Use a more specific label.")
                }
                val clicked = clickNodeOrClickableParent(distinct.single())
                found.forEach { runCatching { it.recycle() } }
                return AccessibilityActionReceipt(
                    clicked,
                    if (clicked) {
                        "Android accepted the exact-label tap for '" + target + "'. The resulting app state still needs postcondition verification."
                    } else {
                        "The matching text is not exposed as an enabled clickable control."
                    }
                )
            } finally {
                runCatching { root.recycle() }
            }
        }

        /** Set text only in one uniquely matched, non-password editable field. */
        fun setTextInExactField(
            context: Context,
            fieldLabel: String,
            value: String,
            ownerApproved: Boolean
        ): AccessibilityActionReceipt {
            if (!isConnected(context)) return AccessibilityActionReceipt(false, "DEADSHOT Accessibility is not enabled.")
            val label = fieldLabel.trim()
            val text = value
            if (label.isBlank() || label.length > MAX_ACTION_LABEL_CHARS ||
                text.length > MAX_TYPED_TEXT_CHARS
            ) return AccessibilityActionReceipt(false, "The field label or text exceeds the safe input limit.")
            if (SENSITIVE_FIELD_LABEL.containsMatchIn(label)) {
                return AccessibilityActionReceipt(false, "Password, PIN, OTP, card and authentication fields are excluded from automated text entry.")
            }
            val service = activeService ?: return AccessibilityActionReceipt(false, "Accessibility service is not live.")
            val root = runCatching { service.rootInActiveWindow }.getOrNull()
                ?: return AccessibilityActionReceipt(false, "The foreground app exposes no accessible UI tree.")
            try {
                val screenText = visibleTextForAction(root)
                val financialContext = label + "\n" + text + "\n" + screenText
                if ((ActionRiskPolicy.decision(ActionKind.EDIT_LOCAL_DRAFT, financialContext).required ||
                        ActionRiskPolicy.isFinancialOperation(ActionKind.EDIT_LOCAL_DRAFT, financialContext)) && !ownerApproved) {
                    return AccessibilityActionReceipt(false, "Payment-related field entry withheld. It requires the workflow's explicit owner-approval step.")
                }
                val found = findExactVisibleNodes(root, label, editableOnly = true)
                    .filter { node ->
                        node.isVisibleToUser && node.isEditable && node.isEnabled &&
                            !node.isPassword && exactLabelMatch(node, label)
                    }
                val distinct = distinctByBounds(found)
                if (distinct.isEmpty()) {
                    found.forEach { runCatching { it.recycle() } }
                    return AccessibilityActionReceipt(false, "No exact visible editable field was found for: " + label)
                }
                if (distinct.size > 1) {
                    found.forEach { runCatching { it.recycle() } }
                    return AccessibilityActionReceipt(false, "More than one editable field matches that label. No text was entered.")
                }
                val node = distinct.single()
                val arguments = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
                }
                val accepted = runCatching {
                    node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)
                }.getOrDefault(false)
                found.forEach { runCatching { it.recycle() } }
                return AccessibilityActionReceipt(
                    accepted,
                    if (accepted) "Android accepted text entry into the uniquely matched field. The stored value was not read back."
                    else "Android rejected the text-entry action."
                )
            } finally {
                runCatching { root.recycle() }
            }
        }

        /** A bounded full-screen swipe; coordinates are derived from the current display. */
        fun scroll(context: Context, down: Boolean): AccessibilityActionReceipt {
            if (!isConnected(context)) return AccessibilityActionReceipt(false, "DEADSHOT Accessibility is not enabled.")
            val service = activeService ?: return AccessibilityActionReceipt(false, "Accessibility service is not live.")
            val metrics = context.resources.displayMetrics
            val x = metrics.widthPixels * 0.5f
            val startY = if (down) metrics.heightPixels * 0.78f else metrics.heightPixels * 0.28f
            val endY = if (down) metrics.heightPixels * 0.28f else metrics.heightPixels * 0.78f
            val path = android.graphics.Path().apply {
                moveTo(x, startY)
                lineTo(x, endY)
            }
            val gesture = android.accessibilityservice.GestureDescription.Builder()
                .addStroke(android.accessibilityservice.GestureDescription.StrokeDescription(path, 0L, 320L))
                .build()
            val dispatched = runCatching { service.dispatchGesture(gesture, null, null) }.getOrDefault(false)
            return AccessibilityActionReceipt(
                dispatched,
                if (dispatched) "Android accepted a bounded screen scroll gesture. The visible result has not yet been verified."
                else "Android did not accept the scroll gesture."
            )
        }

        /**
         * Search the foreground accessibility tree by exact text, content
         * description or editable-field hint. Bounds are copied so callers can
         * safely release returned nodes without recycling the Android root.
         */
        private fun findExactVisibleNodes(
            root: AccessibilityNodeInfo,
            target: String,
            editableOnly: Boolean
        ): List<AccessibilityNodeInfo> {
            val matches = mutableListOf<AccessibilityNodeInfo>()
            var visited = 0
            fun visit(node: AccessibilityNodeInfo, depth: Int) {
                if (visited >= MAX_ACTION_TREE_NODES || depth > MAX_ACTION_TREE_DEPTH) return
                visited++
                if (node.isVisibleToUser &&
                    (!editableOnly || node.isEditable) &&
                    !node.isPassword &&
                    exactLabelMatch(node, target)
                ) {
                    matches += AccessibilityNodeInfo.obtain(node)
                }
                val childCount = node.childCount.coerceAtMost(MAX_ACTION_CHILDREN)
                for (index in 0 until childCount) {
                    val child = runCatching { node.getChild(index) }.getOrNull() ?: continue
                    try {
                        visit(child, depth + 1)
                    } finally {
                        runCatching { child.recycle() }
                    }
                }
            }
            visit(root, 0)
            return matches
        }

        private fun exactLabelMatch(node: AccessibilityNodeInfo, target: String): Boolean {
            val text = node.text?.toString()?.trim().orEmpty()
            val description = node.contentDescription?.toString()?.trim().orEmpty()
            val hint = node.hintText?.toString()?.trim().orEmpty()
            return text.equals(target, ignoreCase = true) ||
                description.equals(target, ignoreCase = true) ||
                hint.equals(target, ignoreCase = true)
        }

        private fun distinctByBounds(nodes: List<AccessibilityNodeInfo>): List<AccessibilityNodeInfo> {
            val seen = LinkedHashSet<String>()
            return nodes.filter { node ->
                val bounds = Rect()
                runCatching { node.getBoundsInScreen(bounds) }
                val identity = bounds.toShortString()
                seen.add(identity)
            }
        }

        private fun clickNodeOrClickableParent(node: AccessibilityNodeInfo): Boolean {
            var current: AccessibilityNodeInfo? = node
            var owned = false
            repeat(5) {
                val candidate = current ?: return false
                if (candidate.isEnabled && candidate.isVisibleToUser && candidate.isClickable) {
                    val accepted = runCatching {
                        candidate.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    }.getOrDefault(false)
                    if (owned) runCatching { candidate.recycle() }
                    return accepted
                }
                val parent = runCatching { candidate.parent }.getOrNull()
                if (owned) runCatching { candidate.recycle() }
                current = parent
                owned = true
            }
            if (owned) current?.let { runCatching { it.recycle() } }
            return false
        }

        private fun visibleTextForAction(root: AccessibilityNodeInfo): String {
            val output = StringBuilder()
            val seen = LinkedHashSet<String>()
            val count = intArrayOf(0)
            collectVisibleText(root, output, seen, count)
            return output.toString().take(MAX_ACTION_CONTEXT_CHARS)
        }

        private const val MAX_ACTION_LABEL_CHARS = 120
        private const val MAX_TYPED_TEXT_CHARS = 2_000
        private const val MAX_ACTION_CONTEXT_CHARS = 2_500
        private const val MAX_ACTION_TREE_NODES = 500
        private const val MAX_ACTION_TREE_DEPTH = 16
        private const val MAX_ACTION_CHILDREN = 80
        private val SENSITIVE_FIELD_LABEL = Regex(
            """(?i)(password|passcode|pin|otp|one.time.code|cvv|cvc|card number|account number|security code|পাসওয়ার্ড|পাসওয়ার্ড|পিন|ওটিপি|কার্ড নম্বর)"""
        )

        /** Android's installed-service inventory, independent of the enabled toggle. */
        fun isInstalled(context: Context): Boolean {
            val manager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
                ?: return false
            return runCatching {
                manager.installedAccessibilityServiceList.any { entry ->
                    val resolved = entry.resolveInfo?.serviceInfo
                    resolved != null &&
                        resolved.packageName == context.packageName &&
                        resolved.name == DeadshotAccessibilityService::class.java.name
                }
            }.getOrDefault(false)
        }

        fun isEnabled(context: Context): Boolean {
            val expected = ComponentName(context, DeadshotAccessibilityService::class.java)
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == expected }
        }

        /** Process-local liveness check; avoids a stale persisted "connected" flag. */
        fun isConnected(context: Context): Boolean =
            isEnabled(context) && serviceConnected && activeService != null
    }
}
