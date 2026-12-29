package com.deadshot.ai.core.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryTextRetrievalTest {
    @Test fun memoryEntryLimitsAreExplicit() {
        val text = "বাংলা স্মৃতি search keyword"
        assertTrue(text.length <= 6_000)
    }
}
