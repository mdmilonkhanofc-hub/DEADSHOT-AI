package com.deadshot.ai.core.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationHistoryFormatterTest {
    @Test
    fun preservesMoreThanTheUiRecentMessageWindow() {
        val messages = (1..400).map { index ->
            ChatMessage(
                id = "message-$index",
                role = if (index % 2 == 0) "assistant" else "user",
                content = "conversation-entry-$index",
                createdAt = index.toLong(),
                source = "test"
            )
        }

        val formatted = ConversationHistoryFormatter.format(messages)

        assertTrue(formatted.contains("[USER] conversation-entry-1"))
        assertTrue(formatted.contains("[ASSISTANT] conversation-entry-400"))
        assertEquals(400, Regex("\\[(?:USER|ASSISTANT)]").findAll(formatted).count())
    }

    @Test
    fun preservesLongMessageContentWithoutCharacterTruncation() {
        val longContent = "বাংলা-conversation-".repeat(20_000)
        val formatted = ConversationHistoryFormatter.format(
            listOf(
                ChatMessage("1", "user", longContent, 1L, "test"),
                ChatMessage("2", "assistant", "পরবর্তী উত্তর", 2L, "test")
            )
        )

        assertTrue(formatted.contains(longContent))
        assertTrue(formatted.endsWith("[ASSISTANT] পরবর্তী উত্তর"))
    }

    @Test
    fun preservesChronologicalOrderAndMessageBoundaries() {
        val formatted = ConversationHistoryFormatter.format(
            listOf(
                ChatMessage("1", "user", "প্রথম প্রশ্ন", 1L, "test"),
                ChatMessage("2", "assistant", "প্রথম উত্তর", 2L, "test"),
                ChatMessage("3", "user", "দ্বিতীয় প্রশ্ন", 3L, "test")
            )
        )

        assertTrue(formatted.indexOf("প্রথম প্রশ্ন") < formatted.indexOf("প্রথম উত্তর"))
        assertTrue(formatted.indexOf("প্রথম উত্তর") < formatted.indexOf("দ্বিতীয় প্রশ্ন"))
        assertEquals(
            "[USER] প্রথম প্রশ্ন\n\n[ASSISTANT] প্রথম উত্তর\n\n[USER] দ্বিতীয় প্রশ্ন",
            formatted
        )
    }
}
