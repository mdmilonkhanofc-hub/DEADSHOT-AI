package com.deadshot.ai

import com.deadshot.ai.core.device.ScreenTextDelta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenTextDeltaTest {
    @Test
    fun reportsAddedAndRemovedLines() {
        val delta = ScreenTextDelta.compare(
            "Home\nInbox\nOld title",
            "Home\nInbox\nNew title"
        )
        assertEquals(listOf("New title"), delta.addedLines)
        assertEquals(listOf("Old title"), delta.removedLines)
        assertTrue(delta.hasChanges)
    }

    @Test
    fun ignoresWhitespaceOnlyDifferences() {
        val delta = ScreenTextDelta.compare(
            "Account   balance\nSettings",
            "Account balance\nSettings"
        )
        assertTrue(!delta.hasChanges)
    }

    @Test
    fun boundsLongScreenText() {
        val line = "x".repeat(900)
        val delta = ScreenTextDelta.compare("", line)
        assertEquals(500, delta.addedLines.first().length)
        assertEquals(12_000.coerceAtMost(line.length), delta.currentText.length)
    }

    @Test
    fun summarizesVisualOnlyChangesWithoutInventingText() {
        val delta = ScreenTextDelta.compare("same text", "same text")
        assertTrue(delta.dashboardSummary().contains("unchanged"))
    }
}
