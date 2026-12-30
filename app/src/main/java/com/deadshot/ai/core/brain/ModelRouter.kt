package com.deadshot.ai.core.brain

/**
 * One provider admission and selection boundary. Online providers are preferred for AUTO
 * requests; Local is the final permitted fallback. Privacy and group boundaries are never
 * widened by fallback.
 */
class ModelRouter(providers: List<ModelProvider> = emptyList()) {
    @Volatile
    private var providers: List<ModelProvider> = providers.toList()

    @Synchronized
    fun replaceProviders(next: List<ModelProvider>) {
        require(next.map { it.id }.distinct().size == next.size) {
            "Model provider IDs must be unique."
        }
        providers = next.toList()
    }

    /** Returns the ready providers eligible for this exact group, modality and data scope. */
    fun candidates(request: ModelRequest): List<ModelProvider> {
        val snapshot = providers
        val group = request.group
        val eligible = snapshot.filter { provider ->
            isEligible(request, provider, includeIndependentReview = false) &&
                (group == null || provider !is GroupAwareModelProvider ||
                    group in provider.supportedGroups)
        }

        // A normal user request selects the primary provider assigned to its group.
        // The review slot (Gemini 3) is reserved for explicit independent-review work.
        return eligible.sortedWith(
            compareBy<ModelProvider> {
                when {
                    it.isLocal -> 2
                    it is GroupAwareModelProvider && group != null &&
                        group in it.supportedGroups -> 0
                    else -> 1
                }
            }.thenBy {
                (it as? GroupAwareModelProvider)?.routingPriority ?: 50
            }
        )
    }

    /** Exact provider selection for explicit parallel subtask or independent-review work. */
    fun providerFor(request: ModelRequest, providerId: String): ModelProvider? =
        providers.firstOrNull { it.id == providerId && isEligible(
            request, it, includeIndependentReview = true
        ) }

    private fun isEligible(
        request: ModelRequest,
        provider: ModelProvider,
        includeIndependentReview: Boolean
    ): Boolean {
        if (!provider.isReady) return false
        if (request.image != null && !provider.supportsImages) return false
        if (request.group != null && provider is GroupAwareModelProvider) {
            if (request.group !in provider.supportedGroups) return false
            if (!includeIndependentReview && provider.purpose == ProviderPurpose.INDEPENDENT_REVIEW) {
                return false
            }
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
            else ->
                "No configured provider is permitted for this request's group, modality, or data sensitivity."
        }
    }

    fun configuredProviderIds(): List<String> = providers.map { it.id }
    fun hasReadyProvider(): Boolean = providers.any { it.isReady }
    fun hasReadyLocalProvider(): Boolean = providers.any { it.isLocal && it.isReady }
    fun hasReadyOnlineProvider(): Boolean = providers.any { !it.isLocal && it.isReady }
}
