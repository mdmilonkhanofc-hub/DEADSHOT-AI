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
            return DeviceUiAction(
                DeviceUiActionType.DIAL_NUMBER,
                target = normalizePhoneNumber(it.groupValues[1])
            )
        }
        COMPOSE_SMS.find(ownerText.trim())?.let {
            val number = normalizePhoneNumber(it.groupValues[1])
            val message = it.groupValues[2].trim()
            if (message.isBlank()) return null
            return DeviceUiAction(
                DeviceUiActionType.COMPOSE_SMS,
                target = number,
                value = message
            )
        }

        Regex("""^(?:deadshot|ডেডশট)[, ]+(?:open app|launch app)\s+(.{1,100})$""")
            .find(value)?.let {
                return DeviceUiAction(
                    DeviceUiActionType.OPEN_APP,
                    target = it.groupValues[1].trim()
                )
            }
        Regex("""^(?:deadshot|ডেডশট)[, ]+(?:tap text|click text)\s*[:：]\s*(.{1,120})$""")
            .find(value)?.let {
                return DeviceUiAction(
                    DeviceUiActionType.TAP_EXACT_TEXT,
                    target = it.groupValues[1].trim()
                )
            }
        Regex("""^(?:deadshot|ডেডশট)[, ]+type text\s*[:：]\s*(.{1,500})\s+into field\s*[:：]\s*(.{1,100})$""")
            .find(value)?.let {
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

    private fun normalizePhoneNumber(raw: String): String {
        val candidate = raw.trim().replace(Regex("[()\\s.-]"), "")
        require(candidate.matches(Regex("^\\+?[0-9*#]{3,25}$"))) {
            "Phone number contains unsupported characters or is outside the supported length."
        }
        return candidate
    }

    private val DIAL_NUMBER = Regex(
        """^(?:deadshot|ডেডশট)[, ]+(?:dial number|open dialer for|নম্বর ডায়াল করো|নম্বর ডায়াল করো|ডায়ালার খোলো|ডায়ালার খোলো)\\s+([+0-9*#(). -]{3,32})$"""
    )
    private val COMPOSE_SMS = Regex(
        """(?is)^(?:deadshot|ডেডশট)[, ]+(?:compose sms to|sms লিখো|এসএমএস লিখো)\\s+([+0-9*#(). -]{3,32})\\s+(?:message|বার্তা)\\s*[:：]\\s*(.{1,500})$"""
    )

    private fun normalize(value: String): String = value
        .trim()
        .lowercase()
        .replace(Regex("\\s+"), " ")
        .trimEnd('.', '!', '?', '।')
}
