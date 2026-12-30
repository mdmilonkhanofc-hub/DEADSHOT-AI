package com.deadshot.ai.core.providers

import com.deadshot.ai.core.brain.DataSensitivity
import com.deadshot.ai.core.brain.ModelProvider
import com.deadshot.ai.core.brain.ModelRequest
import com.deadshot.ai.core.brain.ModelResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.net.URL

data class GeminiConnectionTestResult(
    val modelId: String,
    val latencyMs: Long,
    val responsePreview: String
)

/**
 * Central policy for every Gemini request. Keeping the allowlist here means a
 * caller cannot bypass the Free Tier model restriction through a skill or
 * stored setting.
 */
internal object GeminiFreeTierPolicy {
    const val ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/interactions"
    const val TEST_PROMPT = "Reply with exactly: OK."

    fun requireAllowedModel(modelId: String) {
        GeminiConfigurationStore.requireFreeModel(modelId)
    }

    fun errorMessage(httpStatus: Int): String = when (httpStatus) {
        400, 404 ->
            "Gemini rejected this model or request. Select a currently supported Free Tier model and test again."
        401 ->
            "Gemini authentication failed (401). New Google AI Studio authorization keys can take up to one minute to activate; wait and retry this same slot. No other key will be selected automatically."
        402 ->
            "Gemini reported a billing/payment requirement. This slot is blocked in zero-paid-usage mode; DEADSHOT will not enable billing or switch to a paid route."
        403 ->
            "Gemini denied this project or key (403). Check project verification, API restrictions, model access, and Free Tier eligibility in Google AI Studio. DEADSHOT will not suggest enabling paid billing."
        429 ->
            "Gemini Free Tier quota or rate limit was reached (429). Limits are shared by the Google Cloud project, not by individual API keys. Wait for the limit to reset; DEADSHOT will not rotate keys to bypass it."
        in 500..599 ->
            "Google Gemini is temporarily unavailable (HTTP $httpStatus). Try this slot again later; no paid fallback will be used."
        else ->
            "Gemini connection test failed (HTTP $httpStatus). Check the key, model access, and project Free Tier status."
    }

    fun networkErrorMessage(error: Throwable): String = when (error) {
        is UnknownHostException ->
            "Could not resolve the Gemini API host. Check the internet connection or DNS, then retry."
        is SocketTimeoutException ->
            "Gemini connection timed out. Check the network and retry the same slot."
        is IOException ->
            "Gemini network request failed. Check the connection and retry the same slot."
        else ->
            "Gemini connection test could not complete. Check the network and retry the same slot."
    }
}

/**
 * Optional online provider using Google's stateless Interactions REST API.
 *
 * Production requests can only read the owner-activated slot. All model IDs
 * are enforced against the dated Free Tier allowlist before network access.
 * Test Connection uses the same endpoint and authentication header but sends
 * only a fixed, non-sensitive prompt.
 */
class GeminiInteractionsProvider(
    private val apiKey: () -> String?,
    private val allowPersonalData: () -> Boolean,
    private val modelId: () -> String
) : ModelProvider {
    override val id: String = "google-gemini-interactions"

    override val supportsPersonalData: Boolean
        get() = allowPersonalData()

    override val isReady: Boolean
        get() = runCatching { !apiKey().isNullOrBlank() }.getOrDefault(false)

    override suspend fun generate(request: ModelRequest): Result<ModelResponse> =
        withContext(Dispatchers.IO) {
            val result = runCatching {
                require(request.sensitivity != DataSensitivity.CONFIDENTIAL) {
                    "Confidential data is never sent to an online provider."
                }
                require(request.sensitivity != DataSensitivity.PERSONAL || allowPersonalData()) {
                    "Personal-data transfer is disabled. Enable the separate privacy setting only after reviewing Google's Free Tier data terms."
                }

                val secret = apiKey()?.trim().orEmpty()
                require(secret.isNotEmpty()) { "No tested and owner-activated Gemini key slot is available." }
                val model = modelId().trim()
                GeminiFreeTierPolicy.requireAllowedModel(model)
                require(request.prompt.isNotBlank()) { "Prompt cannot be blank." }
                require(request.prompt.length <= MAX_PROMPT_CHARS) {
                    "Prompt is too long for this mobile client."
                }

                val answer = postInteraction(secret, model, request.prompt)
                ModelResponse(answer, id)
            }
            result.exceptionOrNull()?.let { error ->
                if (error is CancellationException) throw error
            }
            result
        }

    /**
     * A real minimal generation request: a successful status alone is not
     * enough. The response must contain non-empty model output.
     */
    suspend fun testConnection(apiKeyInput: String, selectedModel: String): Result<GeminiConnectionTestResult> =
        withContext(Dispatchers.IO) {
            val result = runCatching {
                val secret = apiKeyInput.trim()
                require(secret.length in 8..4096) { "Enter a valid Gemini API key." }
                val model = selectedModel.trim()
                GeminiFreeTierPolicy.requireAllowedModel(model)

                val startNanos = System.nanoTime()
                val answer = postInteraction(secret, model, GeminiFreeTierPolicy.TEST_PROMPT)
                val latencyMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(0L)
                GeminiConnectionTestResult(
                    modelId = model,
                    latencyMs = latencyMs,
                    responsePreview = answer.take(MAX_TEST_RESPONSE_PREVIEW_CHARS)
                )
            }.recoverCatching { error ->
                if (error is CancellationException) throw error
                if (error is GeminiHttpException) throw error
                if (error is IllegalArgumentException) throw error
                throw IllegalStateException(GeminiFreeTierPolicy.networkErrorMessage(error), error)
            }
            result.exceptionOrNull()?.let { error ->
                if (error is CancellationException) throw error
            }
            result
        }

    private fun postInteraction(secret: String, model: String, input: String): String {
        val connection = (URL(GeminiFreeTierPolicy.ENDPOINT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            doOutput = true
            useCaches = false
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("x-goog-api-key", secret)
        }

        try {
            // No tools/grounding/paid add-ons are sent. store=false opts out of
            // server-side Interaction storage. The Free Tier data-use terms
            // still apply to the content submitted to Google.
            val payload = JSONObject()
                .put("model", model)
                .put("input", input)
                .put("store", false)

            connection.outputStream.use { stream ->
                stream.write(payload.toString().toByteArray(Charsets.UTF_8))
                stream.flush()
            }

            val status = connection.responseCode
            if (status !in 200..299) {
                throw GeminiHttpException(status, GeminiFreeTierPolicy.errorMessage(status))
            }

            val responseText = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val answer = extractGeminiOutputText(JSONObject(responseText))
            require(answer.isNotBlank()) { "Gemini returned no text output." }
            return answer
        } finally {
            connection.disconnect()
        }
    }

    private class GeminiHttpException(
        val httpStatus: Int,
        message: String
    ) : IllegalStateException(message)

    private companion object {
        const val CONNECT_TIMEOUT_MS = 15_000
        const val READ_TIMEOUT_MS = 45_000
        const val MAX_PROMPT_CHARS = 60_000
        const val MAX_TEST_RESPONSE_PREVIEW_CHARS = 120
    }
}

/**
 * Handles the actual Interactions response shape: output_text convenience
 * field or a steps timeline containing model_output/content/text blocks.
 */
internal fun extractGeminiOutputText(root: JSONObject): String {
    root.optString("output_text").trim().takeIf { it.isNotEmpty() }?.let { return it }
    val output = root.opt("steps") ?: root.opt("output") ?: root.opt("outputs")
    val chunks = mutableListOf<String>()
    collectGeminiOutputText(output, chunks)
    return chunks.joinToString("\n").trim()
}

private fun collectGeminiOutputText(value: Any?, target: MutableList<String>) {
    when (value) {
        is JSONArray -> for (index in 0 until value.length()) collectGeminiOutputText(value.opt(index), target)
        is JSONObject -> {
            val type = value.optString("type")
            if (type == "model_output" || type == "text" || type.isBlank()) {
                val direct = value.optString("text").trim()
                if (direct.isNotEmpty()) target += direct
                else {
                    collectGeminiOutputText(value.opt("content"), target)
                    collectGeminiOutputText(value.opt("parts"), target)
                }
            }
        }
    }
}
