package com.deadshot.ai.core.brain

sealed interface LocalCommand {
    data class CreateNote(val content: String?) : LocalCommand
    data object Help : LocalCommand
    data object Unknown : LocalCommand
}

class LocalCommandParser {
    private val prefixes = listOf(
        "নোট তৈরি করো",
        "নোট তৈরি কর",
        "নোট লিখে রাখো",
        "নোট লিখে রাখ",
        "নোট বানাও",
        "নোট:",
        "create note",
        "save note",
        "note:"
    )

    fun parse(input: String): LocalCommand {
        val value = input.trim()
        if (value.isEmpty()) return LocalCommand.Unknown

        val normalized = value.lowercase()
        if (normalized in setOf("help", "সাহায্য", "কি করতে পারো", "কী করতে পারো")) {
            return LocalCommand.Help
        }

        val prefix = prefixes.firstOrNull { normalized.startsWith(it.lowercase()) }
            ?: return LocalCommand.Unknown

        return LocalCommand.CreateNote(
            value.drop(prefix.length).trim().trimStart(':', '-', '—').trim().ifBlank { null }
        )
    }
}
