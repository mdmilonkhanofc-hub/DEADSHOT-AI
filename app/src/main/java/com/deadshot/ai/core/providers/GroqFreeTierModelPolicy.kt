package com.deadshot.ai.core.providers

/**
 * Conservative Groq Free Plan model registry.
 *
 * The list is intentionally limited to stable text-generation models present in
 * the reviewed Free Plan rate-limit snapshots as of 2026-12-31. The account's
 * active plan is provider-controlled and is not exposed by the public /models
 * catalogue endpoint; DEADSHOT never enables paid-only model IDs or paid fallback.
 *
 * Re-review this registry when Groq changes its Free Plan limits or model lifecycle.
 */
object GroqFreeTierModelPolicy {
    const val REGISTRY_VERSION = "2026-12-31"

    const val GPT_OSS_120B = "openai/gpt-oss-120b"
    const val GPT_OSS_20B = "openai/gpt-oss-20b"
    const val QWEN_38_27B = "qwen/qwen3.8-27b"

    val allowedModelIds: List<String> = listOf(
        GPT_OSS_120B,
        GPT_OSS_20B,
        QWEN_38_27B
    )

    fun isAllowed(modelId: String): Boolean = modelId in allowedModelIds

    fun requireAllowedModel(modelId: String) {
        require(isAllowed(modelId)) {
            "Only reviewed Groq Free Plan text-generation models can be selected."
        }
    }

    fun choose(availableModelIds: Collection<String>, previousSelection: String? = null): String? {
        val available = availableModelIds.toSet()
        previousSelection?.takeIf { it in available && isAllowed(it) }?.let { return it }
        return allowedModelIds.firstOrNull { it in available }
    }
}
