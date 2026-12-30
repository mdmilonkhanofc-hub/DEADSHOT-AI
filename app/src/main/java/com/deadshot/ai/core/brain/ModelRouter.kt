package com.deadshot.ai.core.brain

import com.deadshot.ai.core.providers.ProviderFailureType
import com.deadshot.ai.core.providers.ProviderRequestException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import java.util.concurrent.ConcurrentHashMap

/**
 * One provider admission and selection boundary. Online providers are preferred for AUTO
 * requests; Local is the final permitted fallback. Privacy and group boundaries are never
 * widened by fallback.
 */
class ModelRouter(
    providers: List<ModelProvider> = emptyList(),
    val performanceMetrics: ProviderRuntimeMetrics = ProviderRuntimeMetrics()
) {
    @Volatile
    private var providers: List<ModelProvider> = providers.toList()

    // One shared limiter for chat, specialist workers and explicit parallel DAG tasks.
    // Per-provider mutexes prevent simultaneous writes to the same HTTP adapter session.
    private val globalProviderPermits = Semaphore(MAX_CONCURRENT_PROVIDER_REQUESTS)
    private val providerLocks = ConcurrentHashMap<String, Mutex>()

    init {
        require(this.providers.map { it.id }.distinct().size == this.providers.size) {
            "Model provider IDs must be unique."
        }
    }

    suspend fun <T> withProviderPermit(providerId: String, block: suspend () -> T): T {
        val lock = providerLocks.getOrPut(providerId) { Mutex() }
        var lockAcquired = false
        var permitAcquired = false
        try {
            // Lock the individual slot before taking a global permit so queued requests
            // for one slow provider cannot occupy all global permits and starve other slots.
            lock.lock()
            lockAcquired = true
            globalProviderPermits.acquire()
            permitAcquired = true
            block()
        } finally {
            if (permitAcquired) globalProviderPermits.release()
            if (lockAcquired) lock.unlock()
        }
    }

    @Synchronized
    fun replaceProviders(next: List<ModelProvider>) {
        require(next.map { it.id }.distinct().size == next.size) {
            "Model provider IDs must be unique."
        }
        providers = next.toList()
    }

    /** Returns ready providers ordered by Group affinity and observed runtime latency. */
    fun candidates(
        request: ModelRequest,
        purpose: ProviderPurpose = ProviderPurpose.PRIMARY
    ): List<ModelProvider> {
        val snapshot = providers
        val group = request.group
        val eligible = snapshot.filter { provider ->
            isEligible(request, provider, purpose) &&
                (group == null || provider !is GroupAwareModelProvider ||
                    group in provider.supportedGroups)
        }

        return eligible.sortedWith(
            compareBy<ModelProvider> {
                when {
                    it.isLocal -> 2
                    it is GroupAwareModelProvider && group != null &&
                        group in it.supportedGroups -> 0
                    else -> 1
                }
            }.thenBy {
                // Measured EWMA wins after a successful request. Unmeasured providers use
                // their configured preference, so the assigned Gemini slot starts first.
                performanceMetrics.latencyScore(it.id) ?: (1_000L +
                    ((it as? GroupAwareModelProvider)?.routingPriority ?: 50) * 10L)
            }
        )
    }

    /** Exact provider selection for explicit parallel subtask or independent-review work. */
    fun providerFor(
        request: ModelRequest,
        providerId: String,
        purpose: ProviderPurpose = ProviderPurpose.PRIMARY
    ): ModelProvider? = providers.firstOrNull {
        it.id == providerId && isEligible(request, it, purpose)
    }

    private fun isEligible(
        request: ModelRequest,
        provider: ModelProvider,
        purpose: ProviderPurpose
    ): Boolean {
        if (!provider.isReady ||
            !performanceMetrics.isEligible(provider.id) ||
            !performanceMetrics.isFamilyEligible(provider.family)
        ) return false
        if (request.image != null && !provider.supportsImages) return false
        if (provider is GroupAwareModelProvider) {
            if (request.group != null && request.group !in provider.supportedGroups) return false
            if (provider.purpose != purpose) return false
        }
        val modeAllowed = when (request.providerMode) {
            ProviderMode.LOCAL_ONLY -> provider.isLocal
            ProviderMode.CLOUD_ONLY -> !provider.isLocal
            ProviderMode.AUTO -> true
        }
        if (!modeAllowed) return false
        return when (request.sensitivity) {
            DataSensitivity.PUBLIC -> true
            DataSensitivity.PERSONAL -> provider.isLocal || provider.supportsPersonalData
            DataSensitivity.CONFIDENTIAL -> provider.isLocal
        }
    }

    fun recordSuccess(
        providerId: String,
        elapsedMillis: Long,
        inputTokens: Long? = null,
        outputTokens: Long? = null
    ) {
        performanceMetrics.recordSuccess(
            providerId = providerId,
            elapsedMillis = elapsedMillis,
            inputTokens = inputTokens,
            outputTokens = outputTokens
        )
    }

    fun recordFailure(providerId: String, failure: Throwable) {
        val typed = failure as? ProviderRequestException
        val type = typed?.type ?: when (failure) {
            is SocketTimeoutException, is UnknownHostException, is IOException ->
                ProviderFailureType.TRANSIENT_NETWORK
            else -> ProviderFailureType.UNKNOWN
        }
        performanceMetrics.recordFailure(
            providerId = providerId,
            type = type,
            reason = failure.message ?: failure.javaClass.simpleName,
            retryAfterMillis = typed?.retryAfterMillis
        )
        val family = providers.firstOrNull { it.id == providerId }?.family ?: ProviderFamily.OTHER
        performanceMetrics.recordFamilyFailure(family, type, typed?.retryAfterMillis)
    }

    fun providerHealthSnapshots(): List<ProviderHealthSnapshot> =
        providers.map { performanceMetrics.snapshot(it.id, it.family) }

    /** Reset only one slot after its credential changes; preserve any family quota block. */
    fun resetProviderSlotHealth(providerId: String) = performanceMetrics.reset(providerId)

    /** Called only after the owner reviews quota/billing for the whole provider family. */
    fun resetProviderHealth(providerId: String) {
        val family = providers.firstOrNull { it.id == providerId }?.family
        if (family == null) performanceMetrics.reset(providerId)
        else performanceMetrics.reset(providerId, family)
    }

    fun route(request: ModelRequest): ModelRouteResult =
        candidates(request).firstOrNull()?.let { ModelRouteResult.Available(it) }
            ?: ModelRouteResult.Unavailable(unavailableReason(request))

    private fun unavailableReason(request: ModelRequest): String {
        val snapshot = providers
        return when {
            request.sensitivity == DataSensitivity.CONFIDENTIAL &&
                request.providerMode != ProviderMode.LOCAL_ONLY ->
                "Confidential requests are device-only. Select a ready local model."
            request.providerMode == ProviderMode.CLOUD_ONLY &&
                request.sensitivity == DataSensitivity.PERSONAL ->
                "Personal-data transfer is disabled for the configured cloud providers. Enable the per-provider privacy opt-in in Settings."
            request.image != null ->
                "No ready image-capable provider is permitted for this group and data scope."
            request.providerMode == ProviderMode.LOCAL_ONLY &&
                snapshot.none { it.isLocal && it.isReady } ->
                "No local model is loaded. Cloud inference is not used because Local-only mode was requested."
            snapshot.none { it.isReady } ->
                "No AI provider is configured and ready. Add a provider key and explicitly enable its slot in Settings."
            snapshot.filter { it.isReady }.all {
                !performanceMetrics.isEligible(it.id) || !performanceMetrics.isFamilyEligible(it.family)
            } ->
                "All otherwise-ready providers are in cooldown or blocked after a credential/policy failure."
            else ->
                "No configured provider is permitted for this request's group, modality, or data sensitivity."
        }
    }

    fun configuredProviderIds(): List<String> = providers.map { it.id }
    fun hasReadyProvider(): Boolean = providers.any {
        it.isReady && performanceMetrics.isEligible(it.id) && performanceMetrics.isFamilyEligible(it.family)
    }
    fun hasReadyLocalProvider(): Boolean = providers.any {
        it.isLocal && it.isReady &&
            performanceMetrics.isEligible(it.id) && performanceMetrics.isFamilyEligible(it.family)
    }
    fun hasReadyOnlineProvider(): Boolean = providers.any {
        !it.isLocal && it.isReady &&
            performanceMetrics.isEligible(it.id) && performanceMetrics.isFamilyEligible(it.family)
    }

    companion object {
        const val MAX_CONCURRENT_PROVIDER_REQUESTS = 6
    }
}
