package com.deadshot.ai.core.brain

/**
 * Privacy-aware routing. Local models can process personal and confidential data.
 * Cloud providers can process public data and only explicitly opted-in personal data.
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

    /**
     * Returns every provider permitted to process this request, in preference order.
     * Local is registered first by the runtime and remains the primary provider.
     * Fallback never widens the request's data-sensitivity permissions.
     */
    fun candidates(request: ModelRequest): List<ModelProvider> {
        val snapshot = providers
        return snapshot.filter { provider ->
            provider.isReady &&
                (request.image == null || provider.supportsImages) &&
                when (request.providerMode) {
                    ProviderMode.LOCAL_ONLY -> provider.isLocal
                    ProviderMode.CLOUD_ONLY -> !provider.isLocal
                    ProviderMode.AUTO -> request.image == null || provider.isLocal
                } &&
                when (request.sensitivity) {
                    DataSensitivity.PUBLIC -> true
                    DataSensitivity.PERSONAL -> provider.isLocal || provider.supportsPersonalData
                    DataSensitivity.CONFIDENTIAL -> provider.isLocal
                }
        }.sortedBy { provider ->
            val cloudPreferred = request.providerMode == ProviderMode.AUTO && isComplexOnlineTask(request.prompt)
            when {
                request.providerMode == ProviderMode.LOCAL_ONLY -> if (provider.isLocal) 0 else 20
                provider.isLocal -> if (cloudPreferred) 3 else 0
                provider.id == preferredGeminiSlot(request.prompt) -> if (cloudPreferred || request.providerMode == ProviderMode.CLOUD_ONLY) 0 else 1
                provider.id == "openrouter-free" -> if (cloudPreferred || request.providerMode == ProviderMode.CLOUD_ONLY) 1 else 2
                provider.id.startsWith("gemini-") -> 2 + provider.id.removePrefix("gemini-").toIntOrNull().orZero()
                else -> 20
            }
        }
    }

    private fun isComplexOnlineTask(prompt: String): Boolean {
        val text = prompt.lowercase()
        return prompt.length >= 900 || listOf(
            "implement", "implementation", "debug", "architecture", "research", "compare",
            "analyze", "analysis", "multi-step", "workflow", "repository", "code review",
            "write a report", "deep dive", "plan", "integrate", "build"
        ).any(text::contains)
    }

    /** Skill-group-aware Gemini preference; all other eligible providers remain failover candidates. */
    private fun preferredGeminiSlot(prompt: String): String {
        val text = prompt.lowercase()
        return when {
            listOf("code", "coding", "debug", "program", "kotlin", "java", "repository", "compile").any(text::contains) -> "gemini-02"
            listOf("research", "source", "evidence", "analysis", "document", "fact-check").any(text::contains) -> "gemini-03"
            listOf("image", "audio", "video", "transcribe", "multimedia", "visual", "screenshot").any(text::contains) -> "gemini-04"
            listOf("write", "writing", "story", "script", "content", "creative", "caption").any(text::contains) -> "gemini-05"
            else -> "gemini-01"
        }
    }

    private fun Int?.orZero(): Int = this ?: 0

    fun route(request: ModelRequest): ModelRouteResult {
        val snapshot = providers
        val eligible = candidates(request).firstOrNull()
        return eligible?.let { ModelRouteResult.Available(it) }
            ?: ModelRouteResult.Unavailable(
                when {
                    request.providerMode == ProviderMode.CLOUD_ONLY &&
                        request.sensitivity == DataSensitivity.CONFIDENTIAL ->
                        "Confidential data cannot be sent to OpenRouter or any other cloud provider. Choose the local-only Qwen route."
                    request.providerMode == ProviderMode.CLOUD_ONLY &&
                        snapshot.none { !it.isLocal && it.isReady } ->
                        "No enabled cloud provider is configured. Save and enable a permitted provider in API Settings."
                    request.providerMode == ProviderMode.CLOUD_ONLY &&
                        request.sensitivity == DataSensitivity.PERSONAL &&
                        snapshot.any { !it.isLocal && it.isReady } ->
                        "Personal-data transfer to cloud providers is disabled. Enable the separate per-provider consent in API Settings."
                    request.image != null && request.providerMode != ProviderMode.CLOUD_ONLY &&
                        snapshot.none { it.isReady && it.isLocal && it.supportsImages } ->
                        "Local Qwen vision is not ready. Install the combined Qwen Master Brain + Vision bundle in Security."
                    request.providerMode == ProviderMode.LOCAL_ONLY &&
                        snapshot.none { it.isReady && it.isLocal } ->
                        "Local Qwen is not loaded. Install and load Qwen2.5-1.5B-Instruct in Security."
                    request.sensitivity == DataSensitivity.CONFIDENTIAL ->
                        "Confidential requests are device-only. Load Qwen2.5-1.5B-Instruct to process this message locally."
                    snapshot.none { it.isReady } ->
                        "No AI model is ready. Download and load the local Qwen model or configure the optional OpenRouter free-only route."
                    else ->
                        "No configured AI provider is permitted to process this request's data sensitivity."
                }
            )
    }

    fun configuredProviderIds(): List<String> = providers.map { it.id }

    fun hasReadyProvider(): Boolean = providers.any { it.isReady }

    fun hasReadyLocalProvider(): Boolean = providers.any { it.isLocal && it.isReady }

    fun hasReadyOnlineProvider(): Boolean = providers.any { !it.isLocal && it.isReady }
}
