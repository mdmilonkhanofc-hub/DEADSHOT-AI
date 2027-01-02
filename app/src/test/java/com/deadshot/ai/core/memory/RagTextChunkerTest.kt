package com.deadshot.ai.core.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RagTextChunkerTest {
    @Test
    fun chunksLongBanglaDocumentWithOffsetsAndOverlap() {
        val text = (1..80).joinToString("\n") { index ->
            "অনুচ্ছেদ $index — DEADSHOT local retrieval এবং encrypted document evidence. " +
                "এই বাক্যটি chunk overlap ও source provenance যাচাই করার জন্য পুনরাবৃত্ত করা হচ্ছে।"
        }
        val normalized = text.trim()
        val chunks = RagTextChunker.chunk(normalized, maxCharacters = 320, overlapCharacters = 48)

        assertTrue(chunks.size > 1)
        assertEquals(0, chunks.first().first)
        assertTrue(chunks.all { (start, end, value) ->
            start >= 0 && end > start && end <= normalized.length &&
                value.isNotBlank() && value.length <= 320
        })
        chunks.zipWithNext().forEach { (previous, next) ->
            assertTrue(next.first > previous.first)
            assertTrue(next.first < previous.second)
        }
        assertTrue(chunks.last().second <= normalized.length)
    }

    @Test
    fun shortDocumentProducesOneExactChunk() {
        val text = "বাংলা document evidence"
        val result = RagTextChunker.chunk(text)
        assertEquals(1, result.size)
        assertEquals(Triple(0, text.length, text), result.single())
    }

    @Test
    fun blankDocumentProducesNoChunks() {
        assertTrue(RagTextChunker.chunk(" \n\t ").isEmpty())
    }

    @Test
    fun invalidChunkSettingsAreRejected() {
        var rejected = false
        try {
            RagTextChunker.chunk("sample", maxCharacters = 100, overlapCharacters = 20)
        } catch (_: IllegalArgumentException) {
            rejected = true
        }
        assertTrue(rejected)
        assertFalse(RagTextChunker.chunk("valid", 256, 0).isEmpty())
    }
}
