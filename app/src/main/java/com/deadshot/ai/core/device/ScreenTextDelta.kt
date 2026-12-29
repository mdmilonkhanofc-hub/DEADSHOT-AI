package com.deadshot.ai.core.device

/** Text-only, deterministic comparison between successive changed screen frames. */
data class ScreenTextDelta(
    val addedLines: List<String>,
    val removedLines: List<String>,
    val currentText: String
) {
    val hasChanges: Boolean
        get() = addedLines.isNotEmpty() || removedLines.isNotEmpty()

    fun dashboardSummary(): String = when {
        addedLines.isEmpty() && removedLines.isEmpty() ->
            "Frame changed visually; readable Bengali/English text is unchanged."
        addedLines.isNotEmpty() && removedLines.isEmpty() ->
            "New screen text:\n" + addedLines.joinToString("\n").take(MAX_SUMMARY_CHARS)
        addedLines.isEmpty() && removedLines.isNotEmpty() ->
            "Screen text removed:\n" + removedLines.joinToString("\n").take(MAX_SUMMARY_CHARS)
        else ->
            buildString {
                appendLine("New text:")
                appendLine(addedLines.joinToString("\n").take(MAX_SUMMARY_CHARS / 2))
                appendLine("Removed text:")
                append(removedLines.joinToString("\n").take(MAX_SUMMARY_CHARS / 2))
            }
    }

    companion object {
        private const val MAX_LINES = 240
        private const val MAX_LINE_CHARS = 500
        private const val MAX_SUMMARY_CHARS = 2_400

        fun compare(previous: String, current: String): ScreenTextDelta {
            val oldLines = normalize(previous)
            val newLines = normalize(current)
            val oldSet = oldLines.toHashSet()
            val newSet = newLines.toHashSet()
            return ScreenTextDelta(
                addedLines = newLines.filterNot(oldSet::contains).take(MAX_LINES),
                removedLines = oldLines.filterNot(newSet::contains).take(MAX_LINES),
                currentText = current.take(12_000)
            )
        }

        private fun normalize(value: String): List<String> =
            value.lineSequence()
                .map { it.replace(Regex("\\s+"), " ").trim().take(MAX_LINE_CHARS) }
                .filter(String::isNotBlank)
                .distinct()
                .take(MAX_LINES)
                .toList()
    }
}
