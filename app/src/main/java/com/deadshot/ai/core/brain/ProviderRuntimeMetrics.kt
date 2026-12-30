package com.deadshot.ai.core.brain

import com.deadshot.ai.core.providers.ProviderFailureType
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max

data class ProviderHealthSnapshot(
    val providerId: String,
    val successCount: Long,
    val failureCount: Long,
    val ewmaLatencyMillis: Long?,
    val lastSuccessEpochMillis: Long?,
    val lastFailureEpochMillis: Long?,
    val cooldownUntilEpochMillis: Long,
    val hardBlocked: Boolean,
    val lastFailureType: ProviderFailureType?,
    val lastFailureReason: String?,
    val totalInputTokens: Long?,
    val totalOutputTokens: Long?,
    val familyCooldownUntilEpochMillis: Long = 0L,
    val familyHardBlocked: Boolean = false
) {
    val inCooldown: Boolean get() = System.currentTimeMillis() < cooldownUntilEpochMillis
    val familyInCooldown: Boolean get() =
        System.currentTimeMillis() < familyCooldownUntilEpochMillis
    val healthy: Boolean get() =
        !hardBlocked && !inCooldown && !familyHardBlocked && !familyInCooldown
}

/**
 * Lightweight adaptive routing telemetry. Metrics are process-local observations, not
 * provider-reported quota. Hard blocks require explicit owner reset after credentials,
 * permissions or billing are corrected.
 */
class ProviderRuntimeMetrics {
    private data class MutableStats(
        var successes: Long = 0,
        var failures: Long = 0,
        var ewmaLatency: Double? = null,
        var lastSuccess: Long? = null,
        var lastFailure: Long? = null,
        var cooldownUntil: Long = 0,
        var hardBlocked: Boolean = false,
        var lastFailureType: ProviderFailureType? = null,
        var lastFailureReason: String? = null,
        var inputTokens: Long = 0L,
        var outputTokens: Long = 0L,
        var inputUsageObserved = false,
        var outputUsageObserved = false
    )

    private data class MutableFamilyStats(
        var cooldownUntil: Long = 0L,
        var hardBlocked: Boolean = false
    )

    private val stats = ConcurrentHashMap<String, MutableStats>()
    private val familyStats = ConcurrentHashMap<ProviderFamily, MutableFamilyStats>()

    fun recordSuccess(
        providerId: String,
        elapsedMillis: Long,
        inputTokens: Long? = null,
        outputTokens: Long? = null,
        now: Long = System.currentTimeMillis()
    ) {
        require(providerId.isNotBlank())
        val entry = stats.getOrPut(providerId) { MutableStats() }
        synchronized(entry) {
            entry.successes++
            val sample = max(1L, elapsedMillis).toDouble()
            entry.ewmaLatency = entry.ewmaLatency?.let { it * EWMA_WEIGHT_OLD + sample * EWMA_WEIGHT_NEW } ?: sample
            entry.lastSuccess = now
            if (inputTokens != null && inputTokens >= 0L) {
                entry.inputTokens += inputTokens
                entry.inputUsageObserved = true
            }
            if (outputTokens != null && outputTokens >= 0L) {
                entry.outputTokens += outputTokens
                entry.outputUsageObserved = true
            }
            entry.cooldownUntil = 0
            entry.lastFailureType = null
            entry.lastFailureReason = null
        }
    }

    fun recordFailure(
        providerId: String,
        type: ProviderFailureType,
        reason: String?,
        retryAfterMillis: Long? = null,
        now: Long = System.currentTimeMillis()
    ) {
        require(providerId.isNotBlank())
        val entry = stats.getOrPut(providerId) { MutableStats() }
        synchronized(entry) {
            entry.failures++
            entry.lastFailure = now
            entry.lastFailureType = type
            entry.lastFailureReason = reason?.take(300)
            when (type) {
                ProviderFailureType.MISSING_CREDENTIAL,
                ProviderFailureType.INVALID_CREDENTIAL,
                ProviderFailureType.PERMISSION_DENIED,
                ProviderFailureType.BILLING_OR_QUOTA -> entry.hardBlocked = true
                ProviderFailureType.RATE_LIMITED ->
                    entry.cooldownUntil = max(entry.cooldownUntil, now + (retryAfterMillis ?: RATE_LIMIT_COOLDOWN_MS))
                ProviderFailureType.SERVER_ERROR,
                ProviderFailureType.TRANSIENT_NETWORK ->
                    entry.cooldownUntil = max(entry.cooldownUntil, now + TRANSIENT_COOLDOWN_MS)
                ProviderFailureType.INVALID_REQUEST,
                ProviderFailureType.INVALID_RESPONSE,
                ProviderFailureType.UNKNOWN -> Unit
            }
        }
    }

    /** A quota/billing rejection blocks sibling keys/projects in the same provider family. */
    fun recordFamilyFailure(
        family: ProviderFamily,
        type: ProviderFailureType,
        retryAfterMillis: Long? = null,
        now: Long = System.currentTimeMillis()
    ) {
        if (type != ProviderFailureType.RATE_LIMITED && type != ProviderFailureType.BILLING_OR_QUOTA) return
        val entry = familyStats.getOrPut(family) { MutableFamilyStats() }
        synchronized(entry) {
            when (type) {
                ProviderFailureType.RATE_LIMITED ->
                    entry.cooldownUntil = max(
                        entry.cooldownUntil,
                        now + (retryAfterMillis ?: RATE_LIMIT_COOLDOWN_MS)
                    )
                ProviderFailureType.BILLING_OR_QUOTA -> entry.hardBlocked = true
                else -> Unit
            }
        }
    }

    fun isFamilyEligible(family: ProviderFamily, now: Long = System.currentTimeMillis()): Boolean {
        val entry = familyStats[family] ?: return true
        synchronized(entry) {
            return !entry.hardBlocked && now >= entry.cooldownUntil
        }
    }

    fun isEligible(providerId: String, now: Long = System.currentTimeMillis()): Boolean {
        val entry = stats[providerId] ?: return true
        synchronized(entry) {
            return !entry.hardBlocked && now >= entry.cooldownUntil
        }
    }

    /** Lower scores are preferred after group and online/local policy have been applied. */
    fun latencyScore(providerId: String): Long? {
        val entry = stats[providerId] ?: return null
        synchronized(entry) {
            return entry.ewmaLatency?.toLong()?.coerceAtLeast(1L)
        }
    }

    fun snapshot(
        providerId: String,
        family: ProviderFamily? = null
    ): ProviderHealthSnapshot {
        val entry = stats[providerId]
        val familyEntry = family?.let { familyStats[it] }
        val familyCooldown = familyEntry?.let { synchronized(it) { it.cooldownUntil } } ?: 0L
        val familyBlocked = familyEntry?.let { synchronized(it) { it.hardBlocked } } ?: false
        if (entry == null) return ProviderHealthSnapshot(
            providerId, 0, 0, null, null, null, 0, false, null, null, null, null,
            familyCooldown, familyBlocked
        )
        synchronized(entry) {
            return ProviderHealthSnapshot(
                providerId = providerId,
                successCount = entry.successes,
                failureCount = entry.failures,
                ewmaLatencyMillis = entry.ewmaLatency?.toLong()?.coerceAtLeast(1L),
                lastSuccessEpochMillis = entry.lastSuccess,
                lastFailureEpochMillis = entry.lastFailure,
                cooldownUntilEpochMillis = entry.cooldownUntil,
                hardBlocked = entry.hardBlocked,
                lastFailureType = entry.lastFailureType,
                lastFailureReason = entry.lastFailureReason,
                totalInputTokens = entry.inputTokens.takeIf { entry.inputUsageObserved },
                totalOutputTokens = entry.outputTokens.takeIf { entry.outputUsageObserved },
                familyCooldownUntilEpochMillis = familyCooldown,
                familyHardBlocked = familyBlocked
            )
        }
    }

    fun snapshots(providerIds: Collection<String>): List<ProviderHealthSnapshot> =
        providerIds.distinct().map { snapshot(it) }

    /** Owner action after fixing the slot's key, permission or billing configuration. */
    fun reset(providerId: String) {
        stats.remove(providerId)
    }

    /** Explicit owner reset after checking the quota/billing state for the whole family. */
    fun reset(providerId: String, family: ProviderFamily) {
        stats.remove(providerId)
        familyStats.remove(family)
    }

    companion object {
        private const val EWMA_WEIGHT_OLD = 0.70
        private const val EWMA_WEIGHT_NEW = 0.30
        const val RATE_LIMIT_COOLDOWN_MS = 30_000L
        const val TRANSIENT_COOLDOWN_MS = 8_000L
    }
}
