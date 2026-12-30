package com.deadshot.ai.core.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationContextBuilderTest {
    @Test
    fun retainsEveryEligibleEntryRatherThanTakingOnlyRecentEight() {
        val entries = (1..400).map { index ->
            ConversationContextEntry(
                isUser = index % 2 == 1,
                text = "entry-$index"
            )
        }

        val result = ConversationContextBuilder.build(entries)

        assertTrue(result.startsWith("User: entry-1"))
        assertTrue(result.endsWith("DEADSHOT: entry-400"))
        assertEquals(400, Regex("(?:User|DEADSHOT): entry-").findAll(result).count())
    }

    @Test
    fun retainsLongTextWithoutCharacterTruncation() {
        val longText = "বাংলা-সংলাপ-".repeat(20_000)
        val result = ConversationContextBuilder.build(
            listOf(ConversationContextEntry(isUser = true, text = longText))
        )

        assertEquals("User: $longText", result)
    }

    @Test
    fun excludesOnlyEntriesExplicitlyMarkedAsLocalOnly() {
        val result = ConversationContextBuilder.build(
            listOf(
                ConversationContextEntry(true, "owner question"),
                ConversationContextEntry(false, "local screen observation", includeInModelContext = false),
                ConversationContextEntry(false, "assistant response")
            )
        )

        assertEquals("User: owner question\nDEADSHOT: assistant response", result)
    }
}
