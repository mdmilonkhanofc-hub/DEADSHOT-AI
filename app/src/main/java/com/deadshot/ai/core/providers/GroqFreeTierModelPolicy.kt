package com.deadshot.ai.core.providers

/**
 * Conservative Groq Free Plan model registry.
 *
 * The list is intentionally limited to text-generation models present in
 * Groq's official Free Plan rate-limit table as of 2026-12-31. It is a model
 * allowlist only, not proof that this API key's organization is on the Free plan.
 * The public /models catalogue does not expose billing tier; account-level plan
 * verification and zero-paid-spend enforcement are separate required controls.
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
        QWEN_38_27B,
        GPT_OSS_20B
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
