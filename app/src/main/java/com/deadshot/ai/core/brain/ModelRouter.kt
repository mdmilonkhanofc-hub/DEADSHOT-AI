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
 * requests; Local is the final permitted fallback. Owner-authorized conversation and
 * project content may reach enabled online providers; provider policies and capabilities
 * remain authoritative.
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
    private val providerInFlight = ConcurrentHashMap<String, java.util.concurrent.atomic.AtomicInteger>()

    init {
        require(this.providers.map { it.id }.distinct().size == this.providers.size) {
            "Model provider IDs must be unique."
        }
    }

    suspend fun <T> withProviderPermit(providerId: String, block: suspend () -> T): T {
        val lock = providerLocks.getOrPut(providerId) { Mutex() }
        val inFlight = providerInFlight.getOrPut(providerId) { java.util.concurrent.atomic.AtomicInteger(0) }
        inFlight.incrementAndGet()
        var lockAcquired = false
        var permitAcquired = false
        return try {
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
            inFlight.decrementAndGet()
        }
    }

    /** Includes direct Brain calls and queued work waiting for this provider slot. */
    fun inFlightCount(providerId: String): Int =
        providerInFlight[providerId]?.get()?.coerceAtLeast(0) ?: 0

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
        purpose: ProviderPurpose = request.purpose
    ): List<ModelProvider> {
        val snapshot = providers
        val group = request.group
        val exactGroupCandidates = snapshot.filter { provider ->
            isEligible(request, provider, purpose) &&
                (group == null || provider !is GroupAwareModelProvider ||
                    group in provider.supportedGroups)
        }
        // Fresh web research can use a configured general-text provider when a dedicated
        // research provider is absent or fails. Independent-review purpose and modality
        // checks are still enforced on the fallback request.
        val generalFallbackCandidates = if (group == BrainGroup.REASONING_RESEARCH) {
            val fallbackRequest = request.copy(group = BrainGroup.GENERAL)
            snapshot.filter { provider ->
                isEligible(fallbackRequest, provider, purpose) &&
                    (provider !is GroupAwareModelProvider ||
                        BrainGroup.GENERAL in provider.supportedGroups)
            }
        } else {
            emptyList()
        }
        val exactIds = exactGroupCandidates.map { it.id }.toSet()
        val eligible = (exactGroupCandidates + generalFallbackCandidates)
            .distinctBy { it.id }

        return eligible.sortedWith(
            compareBy<ModelProvider> { if (it.id in exactIds) 0 else 1 }
                .thenBy {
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
        purpose: ProviderPurpose = request.purpose
    ): ModelProvider? = providers.firstOrNull {
        it.id == providerId && isEligible(request, it, purpose)
    }

    private fun isEligible(
        request: ModelRequest,
        provider: ModelProvider,
        purpose: ProviderPurpose
    ): Boolean {
        if (!provider.isReady || !performanceMetrics.isEligible(provider.id)) return false
        // Confidential data must never leave the device. Personal data requires
        // a separate, persisted owner consent for each enabled cloud provider.
        if (!provider.isLocal && request.sensitivity == DataSensitivity.CONFIDENTIAL) return false
        if (!provider.isLocal && request.sensitivity == DataSensitivity.PERSONAL &&
            !provider.supportsPersonalData
        ) return false
        if (request.image != null && !provider.supportsImages) return false
        if (request.media.any { media -> !provider.supportsMedia(media.mimeType) }) return false
        if (purpose == ProviderPurpose.INDEPENDENT_REVIEW &&
            (provider !is GroupAwareModelProvider ||
                provider.purpose != ProviderPurpose.INDEPENDENT_REVIEW)
        ) return false
        if (provider is GroupAwareModelProvider) {
            if (request.group != null && request.group !in provider.supportedGroups) return false
            if (provider.purpose != purpose) return false
        }
        if (!provider.isLocal && request.allowedProviderOrigins.isNotEmpty()) {
            val providerOrigin = provider.endpointOrigin
                ?.trim()
                ?.lowercase()
                ?.removeSuffix("/")
                ?: return false
            val allowedOrigins = request.allowedProviderOrigins
                .map { it.trim().lowercase().removeSuffix("/") }
                .toSet()
            if (providerOrigin !in allowedOrigins) return false
        }
        val modeAllowed = when (request.providerMode) {
            ProviderMode.LOCAL_ONLY -> provider.isLocal
            ProviderMode.CLOUD_ONLY -> !provider.isLocal
            ProviderMode.AUTO -> true
        }
        if (!modeAllowed) return false
        return true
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
    }

    fun providerHealthSnapshots(): List<ProviderHealthSnapshot> =
        performanceMetrics.snapshots(configuredProviderIds())

    /** Reset the affected provider slot after its credential or external policy changes. */
    fun resetProviderSlotHealth(providerId: String) = performanceMetrics.reset(providerId)
    fun resetProviderHealth(providerId: String) = performanceMetrics.reset(providerId)

    fun route(
        request: ModelRequest,
        purpose: ProviderPurpose = request.purpose
    ): ModelRouteResult =
        candidates(request, purpose).firstOrNull()?.let { ModelRouteResult.Available(it) }
            ?: ModelRouteResult.Unavailable(unavailableReason(request, purpose))

    private fun unavailableReason(request: ModelRequest, purpose: ProviderPurpose): String {
        val snapshot = providers
        return when {
            request.sensitivity == DataSensitivity.CONFIDENTIAL &&
                request.providerMode != ProviderMode.LOCAL_ONLY ->
                "Confidential content is restricted to on-device inference; cloud providers are never eligible."
            request.sensitivity == DataSensitivity.PERSONAL &&
                request.providerMode == ProviderMode.CLOUD_ONLY &&
                snapshot.none { !it.isLocal && it.isReady && it.supportsPersonalData } ->
                "Cloud sharing is disabled for personal data. Explicitly enable provider personal-data sharing in Settings, or use Local-only mode."
            request.image != null ->
                "No ready image-capable provider is permitted for this group and data scope."
            request.media.isNotEmpty() ->
                "No ready provider supports every attached media MIME type for this request."
            request.providerMode == ProviderMode.LOCAL_ONLY &&
                snapshot.none { it.isLocal && it.isReady } ->
                "No local model is loaded. Cloud inference is not used because Local-only mode was requested."
            snapshot.none { it.isReady } ->
                "No AI provider is configured and ready. Add a provider key and explicitly enable its slot in Settings."
            snapshot.filter { it.isReady }.all {
                !performanceMetrics.isEligible(it.id)
            } ->
                "All otherwise-ready providers are in cooldown or blocked after a credential/policy failure."
            purpose == ProviderPurpose.INDEPENDENT_REVIEW ->
                "No independently assigned review provider is ready and permitted for this request."
            else ->
                "No configured provider is ready for this request's group, modality or selected routing mode."
        }
    }

    fun configuredProviderIds(): List<String> = providers.map { it.id }
    fun hasReadyProvider(): Boolean = providers.any { it.isReady && performanceMetrics.isEligible(it.id) }
    fun hasReadyLocalProvider(): Boolean = providers.any {
        it.isLocal && it.isReady && performanceMetrics.isEligible(it.id)
    }
    fun hasReadyOnlineProvider(): Boolean = providers.any {
        !it.isLocal && it.isReady && performanceMetrics.isEligible(it.id)
    }

    companion object {
        const val MAX_CONCURRENT_PROVIDER_REQUESTS = 6
    }
}
