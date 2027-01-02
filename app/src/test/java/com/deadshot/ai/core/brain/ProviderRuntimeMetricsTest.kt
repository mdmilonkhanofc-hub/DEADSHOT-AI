package com.deadshot.ai.core.brain

import com.deadshot.ai.core.providers.ProviderFailureType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderRuntimeMetricsTest {
    @Test
    fun restoresPersistedProviderHealthWithoutLosingCooldownOrUsageCounters() {
        val saved = ProviderHealthSnapshot(
            providerId = "gemini-slot-01",
            successCount = 4,
            failureCount = 2,
            ewmaLatencyMillis = 480,
            lastSuccessEpochMillis = 1_700_000_000_000L,
            lastFailureEpochMillis = 1_700_000_001_000L,
            cooldownUntilEpochMillis = 1_700_000_030_000L,
            hardBlocked = false,
            lastFailureType = ProviderFailureType.RATE_LIMITED,
            lastFailureReason = "rate limited",
            totalInputTokens = 120,
            totalOutputTokens = 80
        )
        val metrics = ProviderRuntimeMetrics(initialSnapshots = listOf(saved))
        assertEquals(saved, metrics.snapshot("gemini-slot-01"))
    }

    @Test fun emptySnapshotKeepsProviderUsageUnknown() {
        val snapshot = ProviderRuntimeMetrics().snapshot("gemini-slot-01")
        assertEquals(null, snapshot.totalInputTokens)
        assertEquals(null, snapshot.totalOutputTokens)
        assertEquals(0L, snapshot.successCount)
        assertEquals(0L, snapshot.failureCount)
    }

    @Test fun ewmaLatencyUpdatesFromRealSuccessSamples() {
        val metrics = ProviderRuntimeMetrics()
        metrics.recordSuccess("gemini-slot-01", 100, now = 1_000L)
        metrics.recordSuccess("gemini-slot-01", 200, now = 2_000L)

        assertEquals(130L, metrics.latencyScore("gemini-slot-01"))
        assertEquals(2L, metrics.snapshot("gemini-slot-01").successCount)
    }

    @Test fun rateLimitHonorsRetryAfterCooldown() {
        val metrics = ProviderRuntimeMetrics()
        metrics.recordFailure(
            providerId = "groq-shared",
            type = ProviderFailureType.RATE_LIMITED,
            reason = "Too many requests",
            retryAfterMillis = 5_000L,
            now = 10_000L
        )

        assertFalse(metrics.isEligible("groq-shared", now = 14_999L))
        assertTrue(metrics.isEligible("groq-shared", now = 15_000L))
    }

    @Test fun invalidCredentialsHardBlockUntilOwnerReset() {
        val metrics = ProviderRuntimeMetrics()
        metrics.recordFailure(
            "gemini-slot-02",
            ProviderFailureType.INVALID_CREDENTIAL,
            "API key rejected",
            now = 10_000L
        )

        assertFalse(metrics.isEligible("gemini-slot-02", now = 10_000_000L))
        metrics.reset("gemini-slot-02")
        assertTrue(metrics.isEligible("gemini-slot-02", now = 10_000_000L))
    }

    @Test fun transientNetworkFailureUsesBoundedCooldownNotHardBlock() {
        val metrics = ProviderRuntimeMetrics()
        metrics.recordFailure(
            "gemini-slot-04",
            ProviderFailureType.TRANSIENT_NETWORK,
            "Socket timeout",
            now = 20_000L
        )

        assertFalse(metrics.isEligible("gemini-slot-04", now = 20_001L))
        assertTrue(metrics.isEligible(
            "gemini-slot-04",
            now = 20_000L + ProviderRuntimeMetrics.TRANSIENT_COOLDOWN_MS
        ))
        assertFalse(metrics.snapshot("gemini-slot-04").hardBlocked)
    }
}
