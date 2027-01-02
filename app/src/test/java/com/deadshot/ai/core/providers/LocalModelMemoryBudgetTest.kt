package com.deadshot.ai.core.providers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalModelMemoryBudgetTest {
    @Test
    fun q8ContextAndAudioWorkloadsIncreaseTheAdmissionBudget() {
        val modelBytes = 1_200L * 1024L * 1024L
        val base = LocalModelMemoryBudget.requiredRamBytesWithRuntimePressure(
            modelBytes = modelBytes,
            contextTokens = LocalModelMemoryBudget.DEFAULT_CONTEXT_TOKENS,
            concurrentAudioWorkers = 0
        )
        val withAudio = LocalModelMemoryBudget.requiredRamBytesWithRuntimePressure(
            modelBytes = modelBytes,
            contextTokens = LocalModelMemoryBudget.DEFAULT_CONTEXT_TOKENS,
            concurrentAudioWorkers = 1
        )
        val fullContext = LocalModelMemoryBudget.requiredRamBytesWithRuntimePressure(
            modelBytes = modelBytes,
            contextTokens = LocalModelMemoryBudget.MAX_CONTEXT_TOKENS,
            concurrentAudioWorkers = 0
        )
        assertEquals(448L * 1024L * 1024L, withAudio - base)
        assertEquals(480L * 1024L * 1024L, fullContext - base)
    }

    @Test
    fun budgetIncludesModelWorkingSetUiAndOtherSkills() {
        val modelBytes = 1_000L * 1024L * 1024L
        val required = LocalModelMemoryBudget.requiredRamBytes(modelBytes)
        val expected = modelBytes / 2L + modelBytes / 16L +
            192L * 1024L * 1024L +
            2_048L * 16L * 1024L +
            96L * 1024L * 1024L +
            384L * 1024L * 1024L +
            512L * 1024L * 1024L
        assertEquals(expected, required)
    }

    @Test
    fun keepsAtLeast512MiBFreeAfterAdmissionAnd768MiBDuringAudioCapture() {
        val modelBytes = 1_000L * 1024L * 1024L
        val base = LocalModelMemoryBudget.requiredRamBytesWithRuntimePressure(
            modelBytes = modelBytes,
            contextTokens = LocalModelMemoryBudget.DEFAULT_CONTEXT_TOKENS
        )
        val audio = LocalModelMemoryBudget.requiredRamBytesWithRuntimePressure(
            modelBytes = modelBytes,
            contextTokens = LocalModelMemoryBudget.DEFAULT_CONTEXT_TOKENS,
            concurrentAudioWorkers = 1
        )
        assertEquals(512L * 1024L * 1024L, base - (
            modelBytes / 2L + modelBytes / 16L + 192L * 1024L * 1024L +
                2_048L * 16L * 1024L + 96L * 1024L * 1024L +
                384L * 1024L * 1024L
        ))
        assertEquals(960L * 1024L * 1024L, audio - (
            modelBytes / 2L + modelBytes / 16L + 192L * 1024L * 1024L +
                2_048L * 16L * 1024L + 96L * 1024L * 1024L +
                384L * 1024L * 1024L
        ))
    }

    @Test
    fun choosesLargestContextThatFitsAndFallsBackSafely() {
        val modelBytes = 1_200L * 1024L * 1024L
        val atSixteenK = LocalModelMemoryBudget.requiredRamBytesWithRuntimePressure(
            modelBytes = modelBytes,
            contextTokens = 16_384
        )
        val atThirtyTwoK = LocalModelMemoryBudget.requiredRamBytesWithRuntimePressure(
            modelBytes = modelBytes,
            contextTokens = 32_768
        )
        assertEquals(
            16_384,
            LocalModelMemoryBudget.largestAdmissibleContextTokens(atSixteenK, modelBytes)
        )
        assertEquals(
            32_767,
            LocalModelMemoryBudget.largestAdmissibleContextTokens(atThirtyTwoK - 1, modelBytes)
        )
        val arbitraryContext = 12_345
        val arbitraryBudget = LocalModelMemoryBudget.requiredRamBytesWithRuntimePressure(
            modelBytes = modelBytes,
            contextTokens = arbitraryContext
        )
        assertEquals(
            arbitraryContext,
            LocalModelMemoryBudget.largestAdmissibleContextTokens(arbitraryBudget, modelBytes)
        )
        val minimum = LocalModelMemoryBudget.requiredRamBytesWithRuntimePressure(
            modelBytes = modelBytes,
            contextTokens = LocalModelMemoryBudget.MIN_CONTEXT_TOKENS
        )
        assertEquals(
            0,
            LocalModelMemoryBudget.largestAdmissibleContextTokens(minimum - 1, modelBytes)
        )
    }

    @Test
    fun mmapModelCanUseAvailableFourGiBRamWithContextDynamicallyReduced() {
        val modelBytes = 1_285_494_304L
        val availableRam = 2_048L * 1024L * 1024L
        val selected = LocalModelMemoryBudget.largestAdmissibleContextTokens(
            availableRamBytes = availableRam,
            modelBytes = modelBytes
        )
        assertTrue("A 4 GiB device with 2 GiB currently available should admit a safe context.", selected >= LocalModelMemoryBudget.MIN_CONTEXT_TOKENS)
        assertTrue("Context must remain within Qwen's native window.", selected <= LocalModelMemoryBudget.MAX_CONTEXT_TOKENS)
        assertTrue("Context should shrink below 32K when RAM is constrained.", selected < LocalModelMemoryBudget.MAX_CONTEXT_TOKENS)
    }

    @Test
    fun importedModelCacheEstimateIsMoreConservativeThanPinnedQwen() {
        val modelBytes = 1_200L * 1024L * 1024L
        val qwen = LocalModelMemoryBudget.requiredRamBytesWithRuntimePressure(
            modelBytes = modelBytes,
            contextTokens = 4_096,
            contextBytesPerToken = LocalModelMemoryBudget.QWEN_Q8_CONTEXT_BYTES_PER_TOKEN
        )
        val imported = LocalModelMemoryBudget.requiredRamBytesWithRuntimePressure(
            modelBytes = modelBytes,
            contextTokens = 4_096,
            contextBytesPerToken = LocalModelMemoryBudget.IMPORTED_CONTEXT_BYTES_PER_TOKEN
        )
        assertEquals(192L * 1024L * 1024L, imported - qwen)
    }

    @Test
    fun canAdmitUsesExactBoundary() {
        val modelBytes = 1_200L * 1024L * 1024L
        val required = LocalModelMemoryBudget.requiredRamBytesWithRuntimePressure(
            modelBytes = modelBytes,
            concurrentAudioWorkers = 1
        )
        assertTrue(LocalModelMemoryBudget.canAdmit(required, modelBytes, concurrentAudioWorkers = 1))
        assertFalse(LocalModelMemoryBudget.canAdmit(required - 1, modelBytes, concurrentAudioWorkers = 1))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNegativeContextSize() {
        LocalModelMemoryBudget.requiredRamBytesWithRuntimePressure(
            1_000L,
            contextTokens = -1
        )
    }

    @Test
    fun supportsImportedNativeContextBeyondFormerFourKCeiling() {
        val modelBytes = 1_200L * 1024L * 1024L
        val contextTokens = 48_321
        val required = LocalModelMemoryBudget.requiredRamBytesWithRuntimePressure(
            modelBytes = modelBytes,
            contextTokens = contextTokens,
            contextBytesPerToken = LocalModelMemoryBudget.IMPORTED_CONTEXT_BYTES_PER_TOKEN
        )
        assertEquals(
            contextTokens,
            LocalModelMemoryBudget.largestAdmissibleContextTokens(
                availableRamBytes = required,
                modelBytes = modelBytes,
                modelMaxContextTokens = Int.MAX_VALUE,
                contextBytesPerToken = LocalModelMemoryBudget.IMPORTED_CONTEXT_BYTES_PER_TOKEN
            )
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
