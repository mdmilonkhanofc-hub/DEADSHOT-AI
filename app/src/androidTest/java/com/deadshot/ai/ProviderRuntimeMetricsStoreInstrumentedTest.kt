package com.deadshot.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.deadshot.ai.core.brain.ProviderHealthSnapshot
import com.deadshot.ai.core.brain.ProviderRuntimeMetricsStore
import com.deadshot.ai.core.providers.ProviderFailureType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProviderRuntimeMetricsStoreInstrumentedTest {
    @Test
    fun persistsAggregateHealthAndRemovesItOnOwnerReset() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val providerId = "gemini-slot-05"
        val store = ProviderRuntimeMetricsStore(context)
        val expected = ProviderHealthSnapshot(
            providerId = providerId,
            successCount = 2,
            failureCount = 1,
            ewmaLatencyMillis = 240,
            lastSuccessEpochMillis = 1_700_000_000_000L,
            lastFailureEpochMillis = 1_700_000_001_000L,
            cooldownUntilEpochMillis = 1_700_000_031_000L,
            hardBlocked = false,
            lastFailureType = ProviderFailureType.RATE_LIMITED,
            lastFailureReason = "temporary rate limit",
            totalInputTokens = 80,
            totalOutputTokens = 40
        )
        try {
            store.save(providerId, expected)
            val restored = ProviderRuntimeMetricsStore(context).load()
                .single { it.providerId == providerId }
            assertEquals(expected.providerId, restored.providerId)
            assertEquals(expected.successCount, restored.successCount)
            assertEquals(expected.failureCount, restored.failureCount)
            assertEquals(expected.lastFailureType, restored.lastFailureType)
            assertEquals("Provider failure: RATE_LIMITED", restored.lastFailureReason)
            assertEquals(expected.totalInputTokens, restored.totalInputTokens)
            assertEquals(expected.totalOutputTokens, restored.totalOutputTokens)
            store.save(providerId, null)
            assertTrue(ProviderRuntimeMetricsStore(context).load().none { it.providerId == providerId })
        } finally {
            store.save(providerId, null)
        }
    }
}
