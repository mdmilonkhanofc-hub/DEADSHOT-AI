package com.deadshot.ai.core.providers

import com.deadshot.ai.core.brain.DataSensitivity
import com.deadshot.ai.core.brain.ModelProvider
import com.deadshot.ai.core.brain.ModelRequest
import com.deadshot.ai.core.brain.ModelResponse
import com.deadshot.ai.core.brain.ProviderMode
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

data class OpenRouterFreeModel(val id: String, val name: String, val contextLength: Long, val supportsImages: Boolean = false)

data class OpenRouterFreeStatus(
    val enabled: Boolean,
    val configured: Boolean,
    val remainingDailyRequests: Int?,
    val dailyLimit: Int?,
    val freeModels: List<OpenRouterFreeModel>,
    val selectedModel: String?,
    val checkedAt: Long,
    val reason: String?
) {
    val ready: Boolean get() = enabled && configured &&
        remainingDailyRequests != null && remainingDailyRequests > 0 &&
        selectedModel != null && freeModels.any { it.id == selectedModel } && reason == null
}

/**
 * Strict \$0-only OpenRouter provider. It accepts only exact :free catalogue IDs
 * with zero prompt/completion prices, checks /key before every inference, disables
 * provider fallback, and sends no tools or paid plugins.
 */
class OpenRouterFreeProvider(
    private val apiKey: suspend () -> String?,
    private val configuration: OpenRouterFreeConfiguration
) : ModelProvider {
    override val id: String = "openrouter-free"
    override val supportsPersonalData: Boolean
        get() = configuration.isEnabled() && configuration.allowPersonalData()
    override val isLocal: Boolean = false
    override val supportsImages: Boolean
        get() = configuration.isEnabled() && configuration.allowImageDataTransfer() &&
            lastStatus?.freeModels?.any { it.id == configuration.selectedModel() && it.supportsImages } == true
    override val isReady: Boolean get() = configuration.isEnabled() && lastStatus?.ready == true

    private val statusLock = Mutex()
    private val inferenceLock = Mutex()
    @Volatile private var lastStatus: OpenRouterFreeStatus? = null
    private val recentRequestTimes = ArrayDeque<Long>()

    suspend fun refreshStatus(): OpenRouterFreeStatus = statusLock.withLock {
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            if (!configuration.isEnabled()) {
                return@withContext publish(OpenRouterFreeStatus(
                    false, false, null, null, emptyList(),
                    configuration.selectedModel().ifBlank { null }, now,
                    "OpenRouter free-only inference is disabled."
                ))
            }
            val secret = try { apiKey()?.trim().orEmpty() }
            catch (_: Exception) { "" }
            if (secret.isBlank()) {
                return@withContext publish(OpenRouterFreeStatus(
                    true, false, null, null, emptyList(),
                    configuration.selectedModel().ifBlank { null }, now,
                    "No OpenRouter API key is stored in the encrypted vault."
                ))
            }

            try {
                val quota = getJson(KEY_ENDPOINT, secret)
                val data = quota.optJSONObject("data") ?: error("Quota endpoint returned no data.")
                val usage = data.optJSONObject("free_model_daily_requests")
                    ?: error("OpenRouter did not return free-model daily quota data.")
                val remaining = usage.optInt("remaining", -1)
                val dailyLimit = usage.optInt("limit", -1)
                require(remaining >= 0 && dailyLimit > 0) { "OpenRouter quota values are invalid." }

                val catalog = getJson(MODELS_ENDPOINT, secret)
                val raw = catalog.optJSONArray("data") ?: error("Model catalogue data is missing.")
                val models = (0 until raw.length()).mapNotNull { index ->
                    val item = raw.optJSONObject(index) ?: return@mapNotNull null
                    val modelId = item.optString("id").trim()
                    val pricing = item.optJSONObject("pricing") ?: return@mapNotNull null
                    if (!OpenRouterFreeVisionPolicy.isZeroPriceFreeModel(modelId, pricing, requiresImageInput = false)) {
                        return@mapNotNull null
                    }
                    val supportsImages = OpenRouterFreeVisionPolicy.supportsImageInput(item.optJSONObject("architecture")) &&
                        OpenRouterFreeVisionPolicy.isZeroPriceFreeModel(modelId, pricing, requiresImageInput = true)
                    OpenRouterFreeModel(
                        modelId,
                        item.optString("name").takeIf { it.isNotBlank() } ?: modelId,
                        item.optLong("context_length", 0L).coerceAtLeast(0L),
                        supportsImages
                    )
                }.distinctBy { it.id }.sortedBy { it.id }

                val requested = configuration.selectedModel().takeIf { it.isNotBlank() }
                val selected = requested?.takeIf { id -> models.any { it.id == id } }
                val reason = when {
                    remaining <= 0 -> "আজকের free-model quota শেষ; paid model বা fallback ব্যবহার করা হবে না।"
                    models.isEmpty() -> "Live catalogue-এ verified \$0 :free text model পাওয়া যায়নি।"
                    requested == null -> "একটি যাচাইকৃত :free model নির্বাচন করুন।"
                    selected == null -> "Saved model আর live free catalogue-এ নেই; paid substitute করা হবে না।"
                    else -> null
                }
                publish(OpenRouterFreeStatus(true, true, remaining, dailyLimit, models, selected, now, reason))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                publish(OpenRouterFreeStatus(
                    true, true, null, null, emptyList(), configuration.selectedModel().ifBlank { null },
                    now, "Live free-tier check failed closed: " + (failure.message ?: failure.javaClass.simpleName)
                ))
            }
        }
    }

    override suspend fun generate(request: ModelRequest): Result<ModelResponse> = withContext(Dispatchers.IO) {
        try {
            inferenceLock.withLock {
                if (request.image != null) {
                    require(request.providerMode == ProviderMode.CLOUD_ONLY) {
                        "Image data is never sent automatically; explicitly select the approved online image route."
                    }
                    require(configuration.allowImageDataTransfer()) {
                        "Image transfer is disabled. Enable the separate image-data setting first."
                    }
                }
                require(request.sensitivity != DataSensitivity.CONFIDENTIAL) {
                    "Confidential data cannot be sent to OpenRouter."
                }
                require(request.sensitivity != DataSensitivity.PERSONAL || configuration.allowPersonalData()) {
                    "Personal-data transfer is disabled in OpenRouter settings."
                }
                require(configuration.isEnabled()) { "OpenRouter free-only inference is disabled." }
                require(request.prompt.isNotBlank() && request.prompt.length <= MAX_PROMPT_CHARS) {
                    "Prompt is empty or too long."
                }

                val gate = refreshStatus()
                require(gate.ready) { gate.reason ?: "OpenRouter free-only route is unavailable." }
                enforceLocalRateLimit()

                val token = apiKey()?.trim().orEmpty()
                require(token.isNotBlank()) { "OpenRouter API key is unavailable." }
                val selected = gate.selectedModel ?: error("No verified :free model is selected.")
                val selectedMetadata = gate.freeModels.firstOrNull { it.id == selected }
                    ?: error("Selected model is not present in the current verified catalogue.")
                if (request.image != null) {
                    require(selectedMetadata.supportsImages && supportsImages) {
                        "The selected :free model does not advertise explicitly zero-cost image input."
                    }
                }
                val body = if (request.image != null) {
                    OpenRouterFreeVisionPolicy.buildResponsesImagePayload(selected, request.prompt, request.image)
                } else {
                    JSONObject()
                        .put("model", selected)
                        .put("messages", JSONArray().put(
                            JSONObject().put("role", "user").put("content", request.prompt)
                        ))
                        .put("max_tokens", MAX_OUTPUT_TOKENS)
                        .put("stream", false)
                        .put("provider", JSONObject()
                            .put("allow_fallbacks", false)
                            .put("data_collection", "deny")
                        )
                }
                val response = if (request.image != null) {
                    postJson(RESPONSES_ENDPOINT, token, body)
                } else {
                    postJson(CHAT_ENDPOINT, token, body)
                }
                val actualModel = response.optString("model")
                require(actualModel == selected && actualModel.endsWith(":free")) {
                    "Returned model identity does not match the selected :free endpoint."
                }
                val usage = response.optJSONObject("usage")
                val reportedCost = usage?.opt("cost") ?: usage?.opt("total_cost")
                if (reportedCost != null && reportedCost != JSONObject.NULL) {
                    require(reportedCost.toString().toDoubleOrNull() == 0.0) {
                        "OpenRouter reported a non-zero cost for the selected :free request; result rejected."
                    }
                }
                val answer = if (request.image != null) {
                    OpenRouterFreeVisionPolicy.extractResponsesOutputText(response)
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

    private fun isZeroPriceFreeModel(id: String, prompt: String, completion: String): Boolean =
        MODEL_ID.matches(id) && id.endsWith(":free") &&
            prompt.toDoubleOrNull() == 0.0 && completion.toDoubleOrNull() == 0.0

    private fun enforceLocalRateLimit() {
        val now = System.currentTimeMillis()
        synchronized(recentRequestTimes) {
            while (recentRequestTimes.isNotEmpty() && now - recentRequestTimes.first() >= RATE_WINDOW_MS) {
                recentRequestTimes.removeFirst()
            }
            require(recentRequestTimes.size < MAX_LOCAL_RPM) {
                "Local OpenRouter free-model throttle reached. Retry after the window resets."
            }
            recentRequestTimes.addLast(now)
        }
    }

    private fun publish(status: OpenRouterFreeStatus): OpenRouterFreeStatus {
        lastStatus = status
        return status
    }

    private fun getJson(endpoint: String, token: String): JSONObject {
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = STATUS_TIMEOUT_MS
            useCaches = false
            setRequestProperty("Authorization", "Bearer " + token)
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readBounded(MAX_ERROR_RESPONSE_CHARS) }.orEmpty()
            if (code !in 200..299) throw IllegalStateException("OpenRouter status check HTTP " + code + ": " + body.take(300))
            return JSONObject(body)
        } finally {
            connection.disconnect()
        }
    }

    private fun postJson(endpoint: String, token: String, payload: JSONObject): JSONObject {
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = INFERENCE_TIMEOUT_MS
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
            val body = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readBounded(MAX_ERROR_RESPONSE_CHARS) }.orEmpty()
            if (code !in 200..299) throw IllegalStateException("OpenRouter inference HTTP " + code + ": " + body.take(300))
            return JSONObject(body)
        } finally {
            connection.disconnect()
        }
    }

    private fun java.io.Reader.readBounded(maximum: Int): String {
        val result = StringBuilder()
        val buffer = CharArray(8192)
        while (true) {
            val count = read(buffer)
            if (count < 0) break
            require(result.length + count <= maximum) { "OpenRouter response exceeded the payload limit." }
            result.append(buffer, 0, count)
        }
        return result.toString()
    }

    companion object {
        private const val KEY_ENDPOINT = "https://openrouter.ai/api/v1/key"
        private const val MODELS_ENDPOINT = "https://openrouter.ai/api/v1/models"
        private const val CHAT_ENDPOINT = "https://openrouter.ai/api/v1/chat/completions"
        private const val RESPONSES_ENDPOINT = "https://openrouter.ai/api/v1/responses"
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val STATUS_TIMEOUT_MS = 20_000
        private const val INFERENCE_TIMEOUT_MS = 90_000
        private const val MAX_ERROR_RESPONSE_CHARS = 4 * 1024 * 1024
        private const val MAX_PROMPT_CHARS = 24_000
        private const val MAX_OUTPUT_TOKENS = 2048
        private const val RATE_WINDOW_MS = 60_000L
        private const val MAX_LOCAL_RPM = 20
        private val MODEL_ID = Regex("^[A-Za-z0-9][A-Za-z0-9._/-]{1,180}:free$")
    }
}
