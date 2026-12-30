package com.deadshot.ai.core.device

enum class DeviceUiActionType { OPEN_APP, TAP_EXACT_TEXT, TYPE_IN_FIELD, SCROLL_UP, SCROLL_DOWN }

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

    private fun normalize(value: String): String = value
        .trim()
        .lowercase()
        .replace(Regex("\\s+"), " ")
        .trimEnd('.', '!', '?', '।')
}
