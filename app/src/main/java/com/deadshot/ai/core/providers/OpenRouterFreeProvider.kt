package com.deadshot.ai.core.providers

import com.deadshot.ai.core.brain.ModelProvider
import com.deadshot.ai.core.brain.ModelRequest
import com.deadshot.ai.core.brain.ModelResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

data class OpenRouterModel(
    val id: String,
    val name: String,
    val contextLength: Long,
    val supportsImages: Boolean = false
)

data class OpenRouterStatus(
    val enabled: Boolean,
    val configured: Boolean,
    val models: List<OpenRouterModel>,
    val selectedModel: String?,
    val checkedAt: Long,
    val reason: String?,
    @Deprecated("OpenRouter model availability is account-owned; this field is no longer used.")
    val remainingDailyRequests: Int? = null,
    @Deprecated("OpenRouter model availability is account-owned; this field is no longer used.")
    val dailyLimit: Int? = null
) {
    val ready: Boolean get() = enabled && configured && selectedModel != null &&
        models.any { it.id == selectedModel } && reason == null
    @Deprecated("Use models; OpenRouter now supports all account-available models.")
    val freeModels: List<OpenRouterModel> get() = models
}

/**
 * General OpenRouter adapter. It accepts every valid model returned by the account's
 * model catalogue; pricing, quota, rate limits, policy and billing stay provider-owned.
 * The application adds no free-only filter, spend acknowledgement, local RPM throttle,
 * prompt/output token cap or provider fallback restriction.
 */
class OpenRouterModelProvider(
    private val apiKey: suspend () -> String?,
    private val configuration: OpenRouterConfiguration
) : ModelProvider {
    override val id: String = "openrouter"
    override val endpointOrigin: String = "openrouter.ai"
    override val supportsPersonalData: Boolean = true
    override val isLocal: Boolean = false
    override val supportsImages: Boolean
        get() = configuration.isEnabled() &&
            lastStatus?.models?.any { it.id == configuration.selectedModel() && it.supportsImages } == true
    override val isReady: Boolean get() = configuration.isEnabled() && lastStatus?.ready == true

    private val statusLock = Mutex()
    private val inferenceLock = Mutex()
    @Volatile private var lastStatus: OpenRouterStatus? = null

    suspend fun refreshStatus(): OpenRouterStatus = statusLock.withLock {
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            if (!configuration.isEnabled()) {
                return@withContext publish(
                    OpenRouterStatus(false, false, emptyList(),
                        configuration.selectedModel().ifBlank { null }, now,
                        "OpenRouter is disabled.")
                )
            }
            val secret = try {
                apiKey()?.trim().orEmpty()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                ""
            }
            if (secret.isBlank()) {
                return@withContext publish(
                    OpenRouterStatus(true, false, emptyList(),
                        configuration.selectedModel().ifBlank { null }, now,
                        "No OpenRouter API key is stored in the encrypted vault.")
                )
            }

            try {
                val catalog = getJson(MODELS_ENDPOINT, secret)
                val raw = catalog.optJSONArray("data") ?: error("OpenRouter model catalogue data is missing.")
                val models = (0 until raw.length()).mapNotNull { index ->
                    val item = raw.optJSONObject(index) ?: return@mapNotNull null
                    val modelId = item.optString("id").trim()
                    if (!MODEL_ID.matches(modelId)) return@mapNotNull null
                    val modalities = item.optJSONObject("architecture")
                        ?.optJSONArray("input_modalities")
                    val supportsImages = modalities != null &&
                        (0 until modalities.length()).any { modalities.optString(it).equals("image", true) }
                    OpenRouterModel(
                        id = modelId,
                        name = item.optString("name").takeIf { it.isNotBlank() } ?: modelId,
                        contextLength = item.optLong("context_length", 0L).coerceAtLeast(0L),
                        supportsImages = supportsImages
                    )
                }.distinctBy { it.id }.sortedBy { it.id }

                val requested = configuration.selectedModel().takeIf { it.isNotBlank() }
                val selected = requested?.takeIf { id -> models.any { it.id == id } }
                val reason = when {
                    models.isEmpty() -> "The account model catalogue returned no supported model IDs."
                    requested == null -> "Select an available OpenRouter model."
                    selected == null -> "The saved model is no longer present in the current account catalogue."
                    else -> null
                }
                publish(OpenRouterStatus(true, true, models, selected, now, reason))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                publish(
                    OpenRouterStatus(true, true, emptyList(),
                        configuration.selectedModel().ifBlank { null }, now,
                        "OpenRouter model catalogue check failed: " +
                            (failure.message ?: failure.javaClass.simpleName))
                )
            }
        }
    }

    override suspend fun generate(request: ModelRequest): Result<ModelResponse> = withContext(Dispatchers.IO) {
        try {
            inferenceLock.withLock {
                require(configuration.isEnabled()) { "OpenRouter is disabled." }
                require(request.prompt.isNotBlank()) { "Prompt is empty." }

                val status = refreshStatus()
                require(status.ready) { status.reason ?: "OpenRouter model route is unavailable." }

                val token = apiKey()?.trim().orEmpty()
                require(token.isNotBlank()) { "OpenRouter API key is unavailable." }
                val selected = status.selectedModel ?: error("No OpenRouter model is selected.")
                val selectedMetadata = status.models.firstOrNull { it.id == selected }
                    ?: error("Selected model is not present in the current account catalogue.")
                if (request.image != null) {
                    require(selectedMetadata.supportsImages) {
                        "The selected OpenRouter model does not advertise image input."
                    }
                }
                val body = if (request.image != null) {
                    OpenRouterModelPolicy.buildResponsesImagePayload(selected, request.prompt, request.image)
                } else {
                    JSONObject()
                        .put("model", selected)
                        .put("messages", JSONArray().put(
                            JSONObject().put("role", "user").put("content", request.prompt)
                        ))
                        .put("stream", false)
                }
                val response = if (request.image != null) {
                    postJson(RESPONSES_ENDPOINT, token, body)
                } else {
                    postJson(CHAT_ENDPOINT, token, body)
                }
                val answer = if (request.image != null) {
                    OpenRouterModelPolicy.extractResponsesOutputText(response)
                } else {
                    val choices = response.optJSONArray("choices") ?: error("OpenRouter response has no choices.")
                    choices.optJSONObject(0)?.optJSONObject("message")?.optString("content")?.trim().orEmpty()
                }
                require(answer.isNotBlank()) { "OpenRouter returned empty text." }
                Result.success(ModelResponse(answer, id))
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Result.failure(failure)
        }
    }

    private fun publish(status: OpenRouterStatus): OpenRouterStatus {
        lastStatus = status
        return status
    }

    private fun getJson(endpoint: String, token: String): JSONObject {
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = CATALOG_TIMEOUT_MS
            useCaches = false
            setRequestProperty("Authorization", "Bearer " + token)
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(StandardCharsets.UTF_8)
                ?.use { it.readBounded(responseCharacterBudget()) }.orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("OpenRouter model catalogue HTTP " + code + ": " + body.take(300))
            }
            return JSONObject(body)
        } finally {
            connection.disconnect()
        }
    }

    private fun postJson(endpoint: String, token: String, payload: JSONObject): JSONObject {
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = INFERENCE_READ_TIMEOUT_MS
            doOutput = true
            useCaches = false
            setRequestProperty("Authorization", "Bearer " + token)
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("HTTP-Referer", "https://github.com/mdmilonkhanofc-hub/DEADSHOT-AI")
            setRequestProperty("X-Title", "DEADSHOT AI")
        }
        try {
            connection.outputStream.use { output ->
                output.write(payload.toString().toByteArray(StandardCharsets.UTF_8))
                output.flush()
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(StandardCharsets.UTF_8)
                ?.use { it.readBounded(responseCharacterBudget()) }.orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("OpenRouter inference HTTP " + code + ": " + body.take(300))
            }
            return JSONObject(body)
        } finally {
            connection.disconnect()
        }
    }

    private fun responseCharacterBudget(): Int =
        ProviderResponseMemoryBudget.maximumBufferedResponseBytes()
            .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

    private fun java.io.Reader.readBounded(maximum: Int): String {
        val result = StringBuilder()
        val buffer = CharArray(8 * 1024)
        while (true) {
            val count = read(buffer)
            if (count < 0) break
            require(result.length + count <= maximum) {
                "OpenRouter response exceeds current Android heap headroom."
            }
            result.append(buffer, 0, count)
        }
        return result.toString()
    }

    companion object {
        // Authenticated account-scoped catalogue: only models accessible to this API key/workspace.
        private const val MODELS_ENDPOINT = "https://openrouter.ai/api/v1/models/user"
        private const val CHAT_ENDPOINT = "https://openrouter.ai/api/v1/chat/completions"
        private const val RESPONSES_ENDPOINT = "https://openrouter.ai/api/v1/responses"
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val CATALOG_TIMEOUT_MS = 20_000
        private const val INFERENCE_READ_TIMEOUT_MS = 0
        private val MODEL_ID = Regex("^[A-Za-z0-9][A-Za-z0-9._/:@+-]{1,180}$")
    }
}

/** Backwards-compatible type names for callers migrating from the old free-only adapter. */
typealias OpenRouterFreeModel = OpenRouterModel
typealias OpenRouterFreeStatus = OpenRouterStatus
typealias OpenRouterFreeProvider = OpenRouterModelProvider
