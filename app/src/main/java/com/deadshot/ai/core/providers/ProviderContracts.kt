package com.deadshot.ai.core.providers

import com.deadshot.ai.core.brain.ModelRequest
import com.deadshot.ai.core.brain.ModelResponse
import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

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

    companion object {
        /** Retry-After may be delta-seconds or an RFC-1123 HTTP date. */
        fun parseRetryAfterMillis(value: String?, now: Instant = Instant.now()): Long? {
            val normalized = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            normalized.toLongOrNull()?.let { seconds ->
                return (seconds.coerceAtLeast(0L) * 1_000L).coerceAtMost(MAX_RETRY_AFTER_MILLIS)
            }
            return runCatching {
                Duration.between(now, ZonedDateTime.parse(
                    normalized, DateTimeFormatter.RFC_1123_DATE_TIME
                ).toInstant()).toMillis()
                    .coerceAtLeast(0L)
                    .coerceAtMost(MAX_RETRY_AFTER_MILLIS)
            }.getOrNull()
        }

        private const val MAX_RETRY_AFTER_MILLIS = 15L * 60L * 1_000L
    }
}

/** A real incremental provider stream. Providers without native SSE stay generate-only. */
interface StreamingModelProvider {
    suspend fun generateStream(
        request: ModelRequest,
        onText: suspend (String) -> Unit
    ): Result<ModelResponse>
}
