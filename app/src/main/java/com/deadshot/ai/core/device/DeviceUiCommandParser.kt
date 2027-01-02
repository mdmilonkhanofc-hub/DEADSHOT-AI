package com.deadshot.ai.core.device

enum class DeviceUiActionType { OPEN_APP, TAP_EXACT_TEXT, TYPE_IN_FIELD, SCROLL_UP, SCROLL_DOWN, DIAL_NUMBER, COMPOSE_SMS }

data class DeviceUiAction(
    val type: DeviceUiActionType,
    val target: String? = null,
    val value: String? = null
)

/**
 * Narrow, explicit owner-command grammar for the accessibility bridge.
 * Coordinates, arbitrary scripts and model-authored commands are not accepted.
 */
object DeviceUiCommandParser {
    fun parse(ownerText: String): DeviceUiAction? {
        val value = normalize(ownerText)

        DIAL_NUMBER.find(value)?.let {
            val number = normalizePhoneNumber(it.groupValues[1]) ?: return null
            return DeviceUiAction(DeviceUiActionType.DIAL_NUMBER, target = number)
        }
        COMPOSE_SMS.find(ownerText.trim())?.let {
            val number = normalizePhoneNumber(it.groupValues[1]) ?: return null
            val message = it.groupValues[2].trim()
            if (message.isBlank()) return null
            return DeviceUiAction(DeviceUiActionType.COMPOSE_SMS, target = number, value = message)
        }

        Regex("""(?i)^(?:deadshot|ডেডশট)[, ]+(?:open app|launch app)\s+(.{1,100})$""")
            .find(ownerText.trim())?.let {
                return DeviceUiAction(
                    DeviceUiActionType.OPEN_APP,
                    target = it.groupValues[1].trim()
                )
            }
        Regex("""(?i)^(?:deadshot|ডেডশট)[, ]+(?:tap text|click text)\s*[:：]\s*(.{1,120})$""")
            .find(ownerText.trim())?.let {
                return DeviceUiAction(
                    DeviceUiActionType.TAP_EXACT_TEXT,
                    target = it.groupValues[1].trim()
                )
            }
        Regex("""(?is)^(?:deadshot|ডেডশট)[, ]+type text\s*[:：]\s*(.{1,500})\s+into field\s*[:：]\s*(.{1,100})$""")
            .find(ownerText.trim())?.let {
                return DeviceUiAction(
                    DeviceUiActionType.TYPE_IN_FIELD,
                    target = it.groupValues[2].trim(),
                    value = it.groupValues[1].trim()
                )
            }
        Regex("""^(?:deadshot|ডেডশট)[, ]+scroll (up|down)$""")
            .find(value)?.let {
                return DeviceUiAction(
                    if (it.groupValues[1] == "up") DeviceUiActionType.SCROLL_UP else DeviceUiActionType.SCROLL_DOWN
                )
            }
        Regex("""^(?:deadshot|ডেডশট)[, ]+(?:উপরে স্ক্রল|স্ক্রল উপরে)$""")
            .find(value)?.let { return DeviceUiAction(DeviceUiActionType.SCROLL_UP) }
        Regex("""^(?:deadshot|ডেডশট)[, ]+(?:নিচে স্ক্রল|স্ক্রল নিচে)$""")
            .find(value)?.let { return DeviceUiAction(DeviceUiActionType.SCROLL_DOWN) }

        return null
    }

    private fun normalizePhoneNumber(raw: String): String? {
        val candidate = raw.trim().replace(Regex("[()\\s.-]"), "")
        return candidate.takeIf { it.matches(Regex("^\\+?[0-9*#]{3,25}$")) }
    }

    private val DIAL_NUMBER = Regex(
        """^(?:deadshot|ডেডশট)[, ]+(?:dial number|open dialer for|নম্বর ডায়াল করো|নম্বর ডায়াল করো|ডায়ালার খোলো|ডায়ালার খোলো)\s+([+0-9*#(). -]{3,32})$"""
    )
    private val COMPOSE_SMS = Regex(
        """(?is)^(?:deadshot|ডেডশট)[, ]+(?:compose sms to|sms লিখো|এসএমএস লিখো)\s+([+0-9*#(). -]{3,32})\s+(?:message|বার্তা)\s*[:：]\s*(.{1,500})$"""
    )

    private fun normalize(value: String): String = value
        .trim()
        .lowercase()
        .replace(Regex("\\s+"), " ")
        .trimEnd('.', '!', '?', '।')

}

/**
 * Host-side approval policy for exact owner-authored accessibility commands.
 * Routine navigation and scrolling remain frictionless; external, destructive and
 * payment-related targets require a workflow approval before Android is invoked.
 */
object DeviceUiActionRiskPolicy {
    fun requiresOwnerApproval(ownerText: String): Boolean {
        val action = DeviceUiCommandParser.parse(ownerText) ?: return false
        if (action.type == DeviceUiActionType.DIAL_NUMBER ||
            action.type == DeviceUiActionType.COMPOSE_SMS
        ) return true

        val context = listOfNotNull(ownerText, action.target, action.value)
            .joinToString("\n")
        val kind = when (action.type) {
            DeviceUiActionType.TAP_EXACT_TEXT -> com.deadshot.ai.core.domain.ActionKind.NAVIGATE_UI
            DeviceUiActionType.TYPE_IN_FIELD -> com.deadshot.ai.core.domain.ActionKind.EDIT_LOCAL_DRAFT
            else -> return false
        }
        return com.deadshot.ai.core.domain.ActionRiskPolicy.decision(kind, context).required ||
            com.deadshot.ai.core.domain.ActionRiskPolicy.isFinancialOperation(kind, context)
    }

}
