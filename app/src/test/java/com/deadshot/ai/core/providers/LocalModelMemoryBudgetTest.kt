package com.deadshot.ai.core.providers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalModelMemoryBudgetTest {
    @Test
    fun contextAndAudioWorkloadsIncreaseTheAdmissionBudget() {
        val modelBytes = 1_200L * 1024L * 1024L
        val base = LocalModelMemoryBudget.requiredRamBytesWithRuntimePressure(
            modelBytes = modelBytes,
            contextTokens = LocalModelMemoryBudget.MIN_CONTEXT_TOKENS,
            concurrentAudioWorkers = 0
        )
        val withAudio = LocalModelMemoryBudget.requiredRamBytesWithRuntimePressure(
            modelBytes = modelBytes,
            contextTokens = LocalModelMemoryBudget.MIN_CONTEXT_TOKENS,
            concurrentAudioWorkers = 1
        )
        val largerContext = LocalModelMemoryBudget.requiredRamBytesWithRuntimePressure(
            modelBytes = modelBytes,
            contextTokens = LocalModelMemoryBudget.MAX_CONTEXT_TOKENS,
            concurrentAudioWorkers = 0
        )
        assertEquals(24L * 1024L * 1024L, withAudio - base)
        assertEquals(128L * 1024L * 1024L, largerContext - base)
    }

    @Test
    fun modelWorkingSetAndForegroundReserveAreIncluded() {
        val modelBytes = 1_000L * 1024L * 1024L
        val required = LocalModelMemoryBudget.requiredRamBytes(modelBytes)
        val expected = modelBytes + modelBytes / 16L +
            192L * 1024L * 1024L +
            2_048L * 64L * 1024L +
            96L * 1024L * 1024L
        assertEquals(expected, required)
    }

    @Test
    fun canAdmitUsesCompleteMobilePressureBudget() {
        val modelBytes = 1_200L * 1024L * 1024L
        val required = LocalModelMemoryBudget.requiredRamBytesWithRuntimePressure(
            modelBytes = modelBytes,
            concurrentAudioWorkers = 1
        )
        assertTrue(LocalModelMemoryBudget.canAdmit(required, modelBytes, concurrentAudioWorkers = 1))
        assertFalse(LocalModelMemoryBudget.canAdmit(required - 1, modelBytes, concurrentAudioWorkers = 1))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnsupportedContextSize() {
        LocalModelMemoryBudget.requiredRamBytesWithRuntimePressure(
            1_000L,
            contextTokens = 1_024
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsExcessiveAudioWorkerCount() {
        LocalModelMemoryBudget.requiredRamBytesWithRuntimePressure(
            1_000L,
            concurrentAudioWorkers = 5
        )
    }
}
