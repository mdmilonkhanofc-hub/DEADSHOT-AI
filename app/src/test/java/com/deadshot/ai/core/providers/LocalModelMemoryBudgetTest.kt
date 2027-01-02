package com.deadshot.ai.core.providers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalModelMemoryBudgetTest {
    private val mib = 1024L * 1024L

    @Test
    fun contextAllocationGrowsWithAvailableMemory() {
        val modelBytes = 1_000L * mib
        val smaller = LocalModelMemoryBudget.maxSafeContextTokens(
            availableRamBytes = 2_000L * mib,
            modelBytes = modelBytes
        )
        val larger = LocalModelMemoryBudget.maxSafeContextTokens(
            availableRamBytes = 3_000L * mib,
            modelBytes = modelBytes
        )
        assertTrue(smaller > 0)
        assertTrue(larger > smaller)
    }

    @Test
    fun modelTrainingMetadataIsTheOnlyContextCeiling() {
        val context = LocalModelMemoryBudget.maxSafeContextTokens(
            availableRamBytes = 8_000L * mib,
            modelBytes = 1_000L * mib,
            modelTrainedContextTokens = 32_768
        )
        assertEquals(32_768, context)
    }

    @Test
    fun audioAndUiReservesReduceAvailableContext() {
        val modelBytes = 1_000L * mib
        val base = LocalModelMemoryBudget.maxSafeContextTokens(
            availableRamBytes = 3_000L * mib,
            modelBytes = modelBytes,
            uiReserveBytes = 0L
        )
        val withUiAndAudio = LocalModelMemoryBudget.maxSafeContextTokens(
            availableRamBytes = 3_000L * mib,
            modelBytes = modelBytes,
            concurrentAudioWorkers = 1
        )
        assertTrue(withUiAndAudio < base)
    }

    @Test
    fun canAdmitUsesTheCompleteRuntimeReserve() {
        val modelBytes = 1_000L * mib
        val contextTokens = 4_096
        val required = LocalModelMemoryBudget.requiredRamBytesWithRuntimePressure(
            modelBytes = modelBytes,
            contextTokens = contextTokens,
            concurrentAudioWorkers = 1
        )
        assertTrue(LocalModelMemoryBudget.canAdmit(
            required, modelBytes, contextTokens, concurrentAudioWorkers = 1
        ))
        assertFalse(LocalModelMemoryBudget.canAdmit(
            required - 1L, modelBytes, contextTokens, concurrentAudioWorkers = 1
        ))
    }

    @Test
    fun noContextIsReturnedWhenAllRamIsReserved() {
        val context = LocalModelMemoryBudget.maxSafeContextTokens(
            availableRamBytes = 1L,
            modelBytes = 1_000L * mib
        )
        assertEquals(0, context)
    }
}
