package com.deadshot.ai.core.providers

import android.util.Base64
import com.deadshot.ai.core.brain.BrainGroup
import com.deadshot.ai.core.brain.GroupAwareModelProvider
import com.deadshot.ai.core.brain.ModelProvider
import com.deadshot.ai.core.brain.ModelRequest
import com.deadshot.ai.core.brain.ModelResponse
import com.deadshot.ai.core.brain.ProviderPurpose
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

/**
 * One adapter instance per Gemini key. Each instance has its own stable ID, model, group,
 * health identity and request mutex. Key bytes are resolved from ApiKeyVault only at call time.
 */
class GeminiModelProvider(
    override val id: String,
    private val apiKey: suspend () -> String?,
    private val configuration: UnifiedProviderConfiguration
) : ModelProvider, GroupAwareModelProvider, StreamingModelProvider {
    private val definition = UnifiedProviderConfiguration.GEMINI_SLOTS.firstOrNull { it.id == id }
        ?: error("Unknown Gemini slot ID.")

    private val requestLock = Mutex()

    override val supportedGroups: Set<BrainGroup> = setOf(definition.group)
    override val purpose: ProviderPurpose = if (id == "gemini-slot-03") {
        ProviderPurpose.INDEPENDENT_REVIEW
    } else {
        ProviderPurpose.PRIMARY
    }
    override val routingPriority: Int = if (purpose == ProviderPurpose.INDEPENDENT_REVIEW) 80 else 10

    override val supportsPersonalData: Boolean
        get() = configuration.allowsPersonalData(id)

    override val supportsImages: Boolean
        get() = configuration.allowsImageData(id)

    override val isLocal: Boolean = false

    override val isReady: Boolean
        get() = configuration.isEnabled(id) &&
            configuration.hasSpendPolicyAcknowledgement(id) &&
            MODEL_ID.matches(configuration.modelId(id))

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
            "Gemini slot is disabled, lacks owner spend-policy acknowledgement, or has an invalid model ID."
        }
        require(request.image == null || supportsImages) {
            "Image transfer is disabled for this Gemini slot."
        }
        val secret = apiKey()?.trim().orEmpty()
        if (secret.isBlank()) {
            throw ProviderRequestException(
                ProviderFailureType.MISSING_CREDENTIAL, null,
                "No API key is stored for $id."
            )
        }
        val model = configuration.modelId(id)
        return withContext(Dispatchers.IO) {
            val suffix = if (streaming) ":streamGenerateContent?alt=sse" else ":generateContent"
            val connection = (URL("$BASE_URL/models/$model$suffix").openConnection() as HttpURLConnection)
            try {
                connection.requestMethod = "POST"
                connection.connectTimeout = CONNECT_TIMEOUT_MS
                connection.readTimeout = READ_TIMEOUT_MS
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setRequestProperty("x-goog-api-key", secret)
                val payload = buildRequestBody(request).toString().toByteArray(Charsets.UTF_8)
                connection.setFixedLengthStreamingMode(payload.size)
                connection.outputStream.use { it.write(payload) }
                val status = connection.responseCode
                if (status !in 200..299) {
                    val errorBody = readBounded(
                        if (status >= 400) connection.errorStream else connection.inputStream,
                        MAX_ERROR_BYTES
                    )
                    throw mapHttpFailure(status, errorBody)
                }
                if (streaming) {
                    readSse(connection, onText)
                } else {
                    val responseBody = readBounded(connection.inputStream, MAX_RESPONSE_BYTES)
                    val json = JSONObject(responseBody)
                    extractText(json).also {
                        if (it.isBlank()) throw ProviderRequestException(
                            ProviderFailureType.INVALID_RESPONSE, status,
                            "Gemini returned no text candidate."
                        )
                    }
                }.let { text ->
                    ModelResponse(text, id)
                }
            } finally {
                connection.disconnect()
            }
        }
    }

    private fun buildRequestBody(request: ModelRequest): JSONObject {
        val parts = JSONArray().put(JSONObject().put("text", request.prompt))
        request.image?.let { image ->
            parts.put(
                JSONObject().put(
                    "inline_data",
                    JSONObject()
                        .put("mime_type", image.mimeType)
                        .put("data", Base64.encodeToString(image.bytes, Base64.NO_WRAP))
                )
            )
        }
        return JSONObject().put(
            "contents",
            JSONArray().put(JSONObject().put("role", "user").put("parts", parts))
        ).put(
            "generationConfig",
            JSONObject().put("maxOutputTokens", MAX_OUTPUT_TOKENS)
        )
    }

    private suspend fun readSse(
        connection: HttpURLConnection,
        onText: suspend (String) -> Unit
    ): String {
        val accumulated = StringBuilder()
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
                        "Gemini stream contained invalid JSON."
                    )
                }
                val chunk = extractText(json)
                if (chunk.isNotEmpty()) {
                    accumulated.append(chunk)
                    if (accumulated.length > MAX_RESPONSE_CHARS) {
                        throw ProviderRequestException(
                            ProviderFailureType.INVALID_RESPONSE, connection.responseCode,
                            "Gemini response exceeded the configured output limit."
                        )
                    }
                    onText(chunk)
                }
            }
        }
        return accumulated.toString()
    }

    private fun extractText(json: JSONObject): String {
        val candidates = json.optJSONArray("candidates") ?: return ""
        val content = candidates.optJSONObject(0)?.optJSONObject("content") ?: return ""
        val parts = content.optJSONArray("parts") ?: return ""
        return buildString {
            for (index in 0 until parts.length()) {
                val part = parts.optJSONObject(index) ?: continue
                append(part.optString("text").takeIf { it != "null" }.orEmpty())
            }
        }
    }

    private fun mapHttpFailure(status: Int, body: String): ProviderRequestException {
        val message = runCatching {
            JSONObject(body).optJSONObject("error")?.optString("message")
        }.getOrNull()?.takeIf { it.isNotBlank() && it != "null" }
            ?.take(240) ?: "Gemini request failed with HTTP $status."
        val type = when (status) {
            400 -> ProviderFailureType.INVALID_REQUEST
            401 -> ProviderFailureType.INVALID_CREDENTIAL
            403 -> ProviderFailureType.PERMISSION_DENIED
            402 -> ProviderFailureType.BILLING_OR_QUOTA
            429 -> ProviderFailureType.RATE_LIMITED
            in 500..599 -> ProviderFailureType.SERVER_ERROR
            else -> ProviderFailureType.UNKNOWN
        }
        return ProviderRequestException(type, status, message)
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
                        "Provider response exceeded the configured size limit."
                    )
                }
                output.write(buffer, 0, count)
            }
            output.toString(Charsets.UTF_8.name())
        }
    }

    private companion object {
        const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
        const val CONNECT_TIMEOUT_MS = 12_000
        const val READ_TIMEOUT_MS = 90_000
        const val MAX_OUTPUT_TOKENS = 4_096
        const val MAX_RESPONSE_CHARS = 100_000
        const val MAX_RESPONSE_BYTES = 1_500_000
        const val MAX_ERROR_BYTES = 16_384
        val MODEL_ID = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,99}$")
    }
}
