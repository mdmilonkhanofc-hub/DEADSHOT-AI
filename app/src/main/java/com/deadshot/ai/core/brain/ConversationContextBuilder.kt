package com.deadshot.ai.core.brain

/**
 * Builds complete short-term context from visible chat lines.
 *
 * Device observations and other locally sensitive outputs can remain visible
 * in the UI while setting includeInModelContext=false so they are never
 * replayed to a later provider request. All eligible conversation entries
 * are preserved; provider/model context and actual runtime memory remain the limits.
 */
data class ConversationContextEntry(
    val isUser: Boolean,
    val text: String,
    val includeInModelContext: Boolean = true
)

object ConversationContextBuilder {
    fun build(entries: List<ConversationContextEntry>): String =
        entries.asSequence()
            .filter { it.includeInModelContext && it.text.isNotBlank() }
            .joinToString(separator = "\n") { entry ->
                if (entry.isUser) "User: ${entry.text}" else "DEADSHOT: ${entry.text}"
            }
}
