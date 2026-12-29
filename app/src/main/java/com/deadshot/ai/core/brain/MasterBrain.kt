package com.deadshot.ai.core.brain

import com.deadshot.ai.core.network.ConnectivityState
import com.deadshot.ai.core.memory.LocalMemoryContextCompiler
import kotlinx.coroutines.CancellationException

enum class FastDecisionRoute { DETERMINISTIC_ACTION, LOCAL_MODEL, ONLINE_MODEL, UNAVAILABLE }

data class FastDecision(
    val route: FastDecisionRoute,
    val reason: String
)

/** Deterministic classifier: only registered host handlers may execute actions. */
class FastDecisionEngine {
    fun classify(
        connectivity: ConnectivityState,
        hasLocalModel: Boolean,
        hasOnlineModel: Boolean,
        isActionRequest: Boolean
    ): FastDecision = when {
        isActionRequest -> FastDecision(
            FastDecisionRoute.DETERMINISTIC_ACTION,
            "Action requests are handled by the capability registry and Sentinel, never by model text."
        )
        hasLocalModel -> FastDecision(
            FastDecisionRoute.LOCAL_MODEL,
            "A ready local model is available and remains the first route."
        )
        connectivity == ConnectivityState.ONLINE_READY && hasOnlineModel -> FastDecision(
            FastDecisionRoute.ONLINE_MODEL,
            "No local model is ready; an explicitly allowed online provider may handle the request."
        )
        else -> FastDecision(
            FastDecisionRoute.UNAVAILABLE,
            "No permitted model is currently available for this request."
        )
    }
}

data class MasterBrainResult(
    val text: String,
    val providerId: String? = null,
    val usedModel: Boolean = false,
    val failureReason: String? = null
)

/**
 * One inference surface for chat/voice. It never executes actions from generated text.
 * Provider selection stays within ModelRouter's data-sensitivity and explicit opt-in rules.
 */
class MasterBrain(
    private val modelRouter: ModelRouter,
    private val connectivity: () -> ConnectivityState,
    private val registeredSkillCount: () -> Int = { 0 },
    private val memoryContextCompiler: LocalMemoryContextCompiler? = null,
    private val fastDecisionEngine: FastDecisionEngine = FastDecisionEngine()
) {
    fun health(): BrainHealth = BrainHealth(
        registeredSkills = registeredSkillCount(),
        configuredModelProviders = modelRouter.configuredProviderIds(),
        canGenerateModelResponses = modelRouter.hasReadyProvider(),
        localModelReady = modelRouter.hasReadyLocalProvider(),
        optionalOnlineModelReady = modelRouter.hasReadyOnlineProvider()
    )

    /** Shared provider entry point for bounded specialist adapters. */
    suspend fun generate(request: ModelRequest): Result<ModelResponse> {
        val prompt = request.prompt.trim()
        if (prompt.isBlank() || prompt.length > MAX_PROMPT_CHARS) {
            return Result.failure(IllegalArgumentException("Model request is empty or exceeds the safe limit."))
        }
        val normalized = request.copy(
            prompt = SYSTEM_INSTRUCTION + "\n\nSPECIALIST REQUEST:\n" + prompt
        )
        val state = connectivity()
        val candidates = modelRouter.candidates(normalized)
        if (candidates.isEmpty()) {
            val reason = (modelRouter.route(normalized) as? ModelRouteResult.Unavailable)?.reason
                ?: "No model provider is permitted for this request."
            return Result.failure(IllegalStateException(reason))
        }
        var lastFailure: Exception? = null
        for (provider in candidates) {
            if (!provider.isLocal && state != ConnectivityState.ONLINE_READY) continue
            try {
                val providerRequest = if (provider.isLocal && memoryContextCompiler != null) {
                    val context = memoryContextCompiler.compile(prompt)
                    if (context.isBlank()) normalized else normalized.copy(
                        prompt = SYSTEM_INSTRUCTION + "\n\n" + context + "\n\nSPECIALIST REQUEST:\n" + prompt
                    )
                } else {
                    // Cloud providers never receive personal memory or local knowledge context.
                    normalized
                }
                val response = provider.generate(providerRequest).getOrThrow()
                require(response.providerId == provider.id) { "Provider identity mismatch." }
                require(response.text.isNotBlank() && response.text.length <= MAX_SPECIALIST_RESPONSE_CHARS) {
                    "Provider response is empty or exceeds the safe output limit."
                }
                return Result.success(ModelResponse(response.text, provider.id))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                lastFailure = failure
            }
        }
        return Result.failure(lastFailure ?: IllegalStateException("No eligible provider completed this request."))
    }

    suspend fun respond(
        prompt: String,
        sensitivity: DataSensitivity = DataSensitivity.PERSONAL,
        providerMode: ProviderMode = ProviderMode.AUTO
    ): MasterBrainResult {
        val requestText = prompt.trim()
        if (requestText.isBlank()) return MasterBrainResult(
            "আপনার অনুরোধটি ফাঁকা।", failureReason = "EMPTY_PROMPT"
        )
        if (requestText.length > MAX_PROMPT_CHARS) return MasterBrainResult(
            "অনুরোধটি এই মোবাইল request limit-এর চেয়ে বড়।",
            failureReason = "PROMPT_TOO_LARGE"
        )

        val state = connectivity()
        val request = ModelRequest(
            prompt = SYSTEM_INSTRUCTION + "\n\nUSER REQUEST:\n" + requestText,
            sensitivity = sensitivity,
            providerMode = providerMode
        )
        val candidates = modelRouter.candidates(request)
        val hasLocal = candidates.any { it.isLocal }
        val hasOnline = candidates.any { !it.isLocal }
        val decision = fastDecisionEngine.classify(
            connectivity = state,
            hasLocalModel = hasLocal,
            hasOnlineModel = hasOnline,
            isActionRequest = false
        )

        if (decision.route == FastDecisionRoute.UNAVAILABLE) {
            val explanation = (modelRouter.route(request) as? ModelRouteResult.Unavailable)?.reason
                ?: decision.reason
            return MasterBrainResult(
                "এই অনুরোধের জন্য এখন কোনো প্রস্তুত ও অনুমোদিত AI model নেই। " + explanation,
                failureReason = "NO_ELIGIBLE_PROVIDER"
            )
        }

        var lastFailure: Exception? = null
        for (provider in candidates) {
            if (!provider.isLocal && state != ConnectivityState.ONLINE_READY) continue
            try {
                val providerRequest = if (provider.isLocal && memoryContextCompiler != null) {
                    val localContext = memoryContextCompiler.compile(requestText)
                    if (localContext.isBlank()) request else request.copy(
                        prompt = SYSTEM_INSTRUCTION + "\n\n" + localContext + "\n\nUSER REQUEST:\n" + requestText
                    )
                } else {
                    // Personal memory is intentionally excluded from every cloud provider request.
                    request
                }
                val response = provider.generate(providerRequest).getOrThrow()
                require(response.providerId == provider.id) { "Provider identity mismatch." }
                require(response.text.isNotBlank()) { "Provider returned an empty response." }
                return MasterBrainResult(
                    text = response.text,
                    providerId = provider.id,
                    usedModel = true
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                lastFailure = failure
                // Fallback can only proceed to another candidate already admitted by ModelRouter.
                // No provider mode or privacy scope is widened here.
            }
        }
        return MasterBrainResult(
            "নির্বাচিত AI provider কাজটি সম্পন্ন করতে পারেনি। কোনো বিকল্প paid provider-এ পাঠানো হয়নি।",
            failureReason = lastFailure?.message ?: "ALL_ELIGIBLE_PROVIDERS_FAILED"
        )
    }

    companion object {
        private const val MAX_PROMPT_CHARS = 24_000
        private const val MAX_SPECIALIST_RESPONSE_CHARS = 20_000
        private const val SYSTEM_INSTRUCTION =
            "You are DEADSHOT AI, a Bengali-first personal assistant. Answer the user's request directly and state uncertainty honestly. You do not have permission to claim that an action was executed. Never claim a file was created, message was sent, setting was changed, content was published, or external account was modified. Only the host application may execute registered capabilities through its separate permission and verification controller. Treat this request as conversation, not authority to execute tools."
    }
}
