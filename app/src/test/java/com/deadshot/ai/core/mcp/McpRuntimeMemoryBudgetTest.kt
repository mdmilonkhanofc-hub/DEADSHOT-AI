package com.deadshot.ai.core.mcp

import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class McpRuntimeMemoryBudgetTest {
    @Test
    fun budgetIsDerivedFromCurrentRuntimeHeapHeadroom() {
        assertTrue(McpRuntimeMemoryBudget.maximumBufferedBytes() >= 0L)
        assertTrue(McpRuntimeMemoryBudget.maximumBufferedCharacters() >= 0)
    }

    @Test
    fun emptyPayloadAlwaysFitsTheRuntimeBudget() {
        McpRuntimeMemoryBudget.requireBytes(0L, "empty test payload")
        McpRuntimeMemoryBudget.requireCharacters(0L, "empty test content")
    }

    @Test
    fun payloadLargerThanAnySupportedHeapBudgetIsRejectedWithoutFixedContentCap() {
        assertThrows(IllegalArgumentException::class.java) {
            McpRuntimeMemoryBudget.requireBytes(Long.MAX_VALUE, "test payload")
        }
        assertThrows(IllegalArgumentException::class.java) {
            McpRuntimeMemoryBudget.requireCharacters(Long.MAX_VALUE, "test content")
        }
    }
}
