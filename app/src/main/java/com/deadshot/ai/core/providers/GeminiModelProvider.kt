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
import java.net.HttpURLConnection
import java.net.URL

/** Gemini REST adapter with independent key slot, privacy gate and no tool execution. */
class GeminiModelProvider(
    private val slot: GeminiSlot,
    private val configuration: GeminiProviderConfiguration,
    private val apiKey: suspend () -> String?
) : ModelProvider {
    override val id: String get() = slot.id
    override val isLocal: Boolean = false
    override val isReady: Boolean get() = configuration.isEnabled(id) && configuration.hasKey(id)
    override val supportsPersonalData: Boolean get() = isReady && configuration.allowPersonalData(id)
    override val supportsImages: Boolean get() = slot.skillGroup == "multimedia" && isReady && configuration.allowImageTransfer(id)

    override suspend fun generate(request: ModelRequest): Result<ModelResponse> = withContext(Dispatchers.IO) {
        try {
            check(configuration.isEnabled(id)) { "Gemini slot is disabled in API Settings." }
            check(request.sensitivity != DataSensitivity.CONFIDENTIAL) { "Confidential data is device-only." }
            check(request.sensitivity != DataSensitivity.PERSONAL || configuration.allowPersonalData(id)) {
                "Personal-data transfer is disabled for this Gemini slot."
            }
            if (request.image != null) {
                check(slot.skillGroup == "multimedia" && configuration.allowImageTransfer(id)) {
                    "Image transfer is disabled for this Gemini slot."
                }
                check(request.providerMode == com.deadshot.ai.core.brain.ProviderMode.CLOUD_ONLY) {
                    "Image bytes require an explicit CLOUD_ONLY route."
                }
                check(request.image.mimeType == "image/jpeg")
            }
            check(request.prompt.isNotBlank() && request.prompt.length <= 24_000) { "Gemini prompt is empty or too long." }
            check(configuration.reserveDailyRequest(id)) { "This Gemini slot reached its local daily request cap; no request was sent." }
            val secret = apiKey()?.trim().orEmpty()
            check(secret.length >= 20) { "No valid Gemini API key is stored for this slot." }
            val contents = JSONArray()
            val parts = JSONArray().put(JSONObject().put("text", request.prompt))
            request.image?.let { parts.put(JSONObject().put("inline_data", JSONObject()
                .put("mime_type", it.mimeType).put("data", android.util.Base64.encodeToString(it.bytes, android.util.Base64.NO_WRAP)))) }
            contents.put(JSONObject().put("role", "user").put("parts", parts))
            val body = JSONObject().put("contents", contents)
                .put("generationConfig", JSONObject().put("temperature", 0.35).put("maxOutputTokens", 4096))
            val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent")
            val connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"; connectTimeout = 15_000; readTimeout = 45_000
                doOutput = true; setRequestProperty("Content-Type", "application/json")
                setRequestProperty("x-goog-api-key", secret)
            }
            val response = try {
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                check(code in 200..299) { "Gemini HTTP $code: " + text.take(600) }
                text
            } finally { connection.disconnect() }
            val root = JSONObject(response)
            val candidates = root.optJSONArray("candidates") ?: JSONArray()
            val candidate = candidates.optJSONObject(0) ?: error("Gemini returned no candidate.")
            val candidateParts = candidate.optJSONObject("content")?.optJSONArray("parts") ?: JSONArray()
            val output = (0 until candidateParts.length()).mapNotNull { candidateParts.optJSONObject(it)?.optString("text") }
                .filter { it.isNotBlank() }.joinToString("\n").trim()
            check(output.isNotBlank()) { "Gemini returned an empty response." }
            Result.success(ModelResponse(output.take(48_000), id))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Result.failure(failure)
        }
    }
}
