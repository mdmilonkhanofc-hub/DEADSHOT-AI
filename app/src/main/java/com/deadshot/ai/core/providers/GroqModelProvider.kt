package com.deadshot.ai.core.providers

import com.deadshot.ai.core.brain.BrainGroup
import com.deadshot.ai.core.brain.GroupAwareModelProvider
import com.deadshot.ai.core.brain.ModelProvider
import com.deadshot.ai.core.brain.ModelRequest
import com.deadshot.ai.core.brain.ModelResponse
import com.deadshot.ai.core.brain.ProviderFamily
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

data class GroqAvailableModel(
    val id: String,
    val owner: String,
    val active: Boolean
)

private data class GroqCompletion(
    val text: String,
    val inputTokens: Long? = null,
    val outputTokens: Long? = null
)

/** Shared Groq endpoint. Its key is stored separately from all Gemini slot keys. */
class GroqModelProvider(
    private val apiKey: suspend () -> String?,
    private val configuration: UnifiedProviderConfiguration
) : ModelProvider, GroupAwareModelProvider, StreamingModelProvider {
    private val requestLock = Mutex()
    override val family: ProviderFamily = ProviderFamily.GROQ
    override val endpointOrigin: String = "api.groq.com"
    override val id: String = UnifiedProviderConfiguration.GROQ_ID
    override val supportedGroups: Set<BrainGroup> = BrainGroup.entries.toSet()
    override val routingPriority: Int = 30
    override val supportsPersonalData: Boolean
        get() = configuration.allowsPersonalData(id)
    override val supportsImages: Boolean = false
    override val isLocal: Boolean = false
    override val isReady: Boolean
        get() = configuration.isEnabled(id) &&
            configuration.hasDiscoveredModel(id) &&
            GroqFreeTierModelPolicy.isAllowed(configuration.modelId(id)) &&
            MODEL_ID.matches(configuration.modelId(id))

    /** Fetch the account's live model catalogue; availability is not a free-tier or price guarantee. */
    suspend fun listAvailableModels(): Result<List<GroqAvailableModel>> = try {
        val secret = apiKey()?.trim().orEmpty()
        if (secret.isBlank()) {
            throw ProviderRequestException(
                ProviderFailureType.MISSING_CREDENTIAL, null,
                "No Groq API key is stored in the secure vault."
            )
        }
        withContext(Dispatchers.IO) {
            val connection = URL("$BASE_URL/models").openConnection() as HttpURLConnection
            try {
                connection.requestMethod = "GET"
                connection.connectTimeout = CONNECT_TIMEOUT_MS
                connection.readTimeout = CATALOG_READ_TIMEOUT_MS
                connection.setRequestProperty("Authorization", "Bearer $secret")
                val status = connection.responseCode
                if (status !in 200..299) {
                    val errorBody = readBounded(
                        if (status >= 400) connection.errorStream else connection.inputStream,
                        MAX_ERROR_BYTES
                    )
                    throw mapHttpFailure(status, errorBody, connection.getHeaderField("Retry-After"))
                }
                val body = JSONObject(readBounded(connection.inputStream, ProviderResponseMemoryBudget.maximumBufferedResponseBytes().toInt()))
                val array = body.optJSONArray("data") ?: JSONArray()
                buildList {
                    for (index in 0 until array.length()) {
                        val entry = array.optJSONObject(index) ?: continue
                        val id = entry.optString("id").trim()
                        if (!MODEL_ID.matches(id)) continue
                        add(
                            GroqAvailableModel(
                                id = id,
                                owner = entry.optString("owned_by").take(120),
                                active = entry.optBoolean("active", true)
                            )
                        )
                    }
                }.filter { it.active }.distinctBy { it.id }.sortedBy { it.id }
            } finally {
                connection.disconnect()
            }
        }.let(Result.Companion::success)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Result.failure(failure)
    }

    override suspend fun generate(request: ModelRequest): Result<ModelResponse> =
        runProviderCall { performRequest(request, streaming = false, onText = {}) }

    override suspend fun generateStream(
        request: ModelRequest,
        onText: suspend (String) -> Unit
    ): Result<ModelResponse> = runProviderCall {
        performRequest(request, streaming = true, onText = onText)
    }

    private suspend fun runProviderCall(block: suspend () -> ModelResponse): Result<ModelResponse> =
        try {
            requestLock.withLock { block() }.let(Result.Companion::success)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Result.failure(failure)
        }

    private suspend fun performRequest(
        request: ModelRequest,
        streaming: Boolean,
        onText: suspend (String) -> Unit
    ): ModelResponse {
        require(isReady) {
            "Groq is disabled, has no stored key, or has no valid model ID."
        }
        require(request.image == null) { "This Groq adapter is text-only; use a verified multimodal provider." }
        val secret = apiKey()?.trim().orEmpty()
        if (secret.isBlank()) {
            throw ProviderRequestException(
                ProviderFailureType.MISSING_CREDENTIAL, null,
                "No Groq API key is stored in the secure vault."
            )
        }
        val model = configuration.modelId(id)
        return withContext(Dispatchers.IO) {
            val connection = (URL("$BASE_URL/chat/completions").openConnection() as HttpURLConnection)
            try {
                connection.requestMethod = "POST"
                connection.connectTimeout = CONNECT_TIMEOUT_MS
                connection.readTimeout = INFERENCE_READ_TIMEOUT_MS
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setRequestProperty("Authorization", "Bearer $secret")
                val payloadObject = JSONObject()
                    .put("model", model)
                    .put("messages", JSONArray().put(
                        JSONObject().put("role", "user").put("content", request.prompt)
                    ))
                    .put("stream", streaming)
                if (streaming) {
                    payloadObject.put("stream_options", JSONObject().put("include_usage", true))
                }
                val payload = payloadObject.toString().toByteArray(Charsets.UTF_8)
                connection.setFixedLengthStreamingMode(payload.size)
                connection.outputStream.use { it.write(payload) }
                val status = connection.responseCode
                if (status !in 200..299) {
                    val errorBody = readBounded(
                        if (status >= 400) connection.errorStream else connection.inputStream,
                        MAX_ERROR_BYTES
                    )
                    throw mapHttpFailure(status, errorBody, connection.getHeaderField("Retry-After"))
                }
                val completion = if (streaming) {
                    readSse(connection, onText)
                } else {
                    val body = JSONObject(readBounded(connection.inputStream, ProviderResponseMemoryBudget.maximumBufferedResponseBytes().toInt()))
                    GroqCompletion(
                        text = body.optJSONArray("choices")?.optJSONObject(0)
                            ?.optJSONObject("message")?.optString("content").orEmpty(),
                        inputTokens = body.optJSONObject("usage")?.optLong("prompt_tokens", -1L)
                            ?.takeIf { it >= 0L },
                        outputTokens = body.optJSONObject("usage")?.optLong("completion_tokens", -1L)
                            ?.takeIf { it >= 0L }
                    )
                }
                if (completion.text.isBlank()) {
                    throw ProviderRequestException(
                        ProviderFailureType.INVALID_RESPONSE, status,
                        "Groq returned an empty completion."
                    )
                }
                ModelResponse(
                    text = completion.text,
                    providerId = id,
                    inputTokens = completion.inputTokens,
                    outputTokens = completion.outputTokens
                )
            } finally {
                connection.disconnect()
            }
        }
    }

    private suspend fun readSse(
        connection: HttpURLConnection,
        onText: suspend (String) -> Unit
    ): GroqCompletion {
        val maxResponseChars = ProviderResponseMemoryBudget.maximumBufferedResponseBytes() / 2L
        val accumulated = StringBuilder()
        var inputTokens: Long? = null
        var outputTokens: Long? = null
        BufferedReader(InputStreamReader(connection.inputStream, Charsets.UTF_8)).use { reader ->
            while (true) {
                val line = reader.readLine() ?: break
                if (!line.startsWith("data:")) continue
                val data = line.substringAfter("data:").trim()
                if (data.isBlank() || data == "[DONE]") continue
                val json = try {
                    JSONObject(data)
                } catch (failure: Exception) {
                    throw ProviderRequestException(
                        ProviderFailureType.INVALID_RESPONSE, connection.responseCode,
                        "Groq stream contained invalid JSON."
                    )
                }
                val usage = json.optJSONObject("usage")
                usage?.optLong("prompt_tokens", -1L)?.takeIf { it >= 0L }?.let { inputTokens = it }
                usage?.optLong("completion_tokens", -1L)?.takeIf { it >= 0L }?.let { outputTokens = it }
                val delta = json.optJSONArray("choices")?.optJSONObject(0)
                    ?.optJSONObject("delta")?.optString("content").orEmpty()
                if (delta.isNotEmpty()) {
                    if (accumulated.length.toLong() + delta.length > maxResponseChars) {
                        throw ProviderRequestException(
                            ProviderFailureType.INVALID_RESPONSE, connection.responseCode,
                            "Groq response exceeded the current Android heap budget."
                        )
                    }
                    accumulated.append(delta)
                    onText(delta)
                }
            }
        }
        return GroqCompletion(accumulated.toString(), inputTokens, outputTokens)
    }

    private fun mapHttpFailure(status: Int, body: String, retryAfter: String?): ProviderRequestException {
        val message = runCatching {
            JSONObject(body).optJSONObject("error")?.optString("message")
                ?: JSONObject(body).optString("message")
        }.getOrNull()?.takeIf { it.isNotBlank() && it != "null" }
            ?.take(240) ?: "Groq request failed with HTTP $status."
        val type = when (status) {
            400 -> ProviderFailureType.INVALID_REQUEST
            401 -> ProviderFailureType.INVALID_CREDENTIAL
            403 -> ProviderFailureType.PERMISSION_DENIED
            402 -> ProviderFailureType.BILLING_OR_QUOTA
            429 -> ProviderFailureType.RATE_LIMITED
            in 500..599 -> ProviderFailureType.SERVER_ERROR
            else -> ProviderFailureType.UNKNOWN
        }
        return ProviderRequestException(type, status, message, ProviderRequestException.parseRetryAfterMillis(retryAfter))
    }

    private fun readBounded(stream: java.io.InputStream?, limit: Int): String {
        if (stream == null) return ""
        return stream.use { input ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8_192)
            var total = 0
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                if (total > limit) {
                    throw ProviderRequestException(
                        ProviderFailureType.INVALID_RESPONSE, null,
                        "Provider response exceeded the current Android heap budget."
                    )
                }
                output.write(buffer, 0, count)
            }
            output.toString(Charsets.UTF_8.name())
        }
    }

    private companion object {
        const val BASE_URL = "https://api.groq.com/openai/v1"
        const val CONNECT_TIMEOUT_MS = 12_000
        const val CATALOG_READ_TIMEOUT_MS = 90_000
        // Per-read idle timeout, not a total generation or output-length cap.
        const val INFERENCE_READ_TIMEOUT_MS = 5 * 60 * 1000
        const val MAX_ERROR_BYTES = 16_384
        val MODEL_ID = Regex("^[A-Za-z0-9][A-Za-z0-9._/-]{0,159}$")
    }
}
