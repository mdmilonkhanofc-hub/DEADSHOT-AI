package com.deadshot.ai.core.providers

import com.deadshot.ai.core.brain.ModelRequest
import com.deadshot.ai.core.brain.ModelResponse

enum class ProviderFailureType {
    MISSING_CREDENTIAL,
    INVALID_CREDENTIAL,
    PERMISSION_DENIED,
    RATE_LIMITED,
    BILLING_OR_QUOTA,
    TRANSIENT_NETWORK,
    SERVER_ERROR,
    INVALID_REQUEST,
    INVALID_RESPONSE,
    UNKNOWN
}

class ProviderRequestException(
    val type: ProviderFailureType,
    val httpStatus: Int?,
    message: String,
    val retryAfterMillis: Long? = null
) : Exception(message) {
    val isCredentialOrPolicyFailure: Boolean
        get() = type == ProviderFailureType.MISSING_CREDENTIAL ||
            type == ProviderFailureType.INVALID_CREDENTIAL ||
            type == ProviderFailureType.PERMISSION_DENIED ||
            type == ProviderFailureType.BILLING_OR_QUOTA
}

/** A real incremental provider stream. Providers without native SSE stay generate-only. */
interface StreamingModelProvider {
    suspend fun generateStream(
        request: ModelRequest,
        onText: suspend (String) -> Unit
    ): Result<ModelResponse>
}
