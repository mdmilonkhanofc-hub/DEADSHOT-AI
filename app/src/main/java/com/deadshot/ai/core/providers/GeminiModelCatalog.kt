package com.deadshot.ai.core.providers

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Authenticated Gemini catalogue discovery.
 *
 * Discovery is intentionally separate from inference: it validates that a key can
 * read the account's model catalogue and selects only model IDs reviewed by the
 * application's Free Tier policy. It does not send a generation prompt or consume
 * generation tokens.
 */
data class GeminiAvailableModel(
    val id: String,
    val displayName: String,
    val inputTokenLimit: Long?,
    val outputTokenLimit: Long?,
    val supportedMethods: Set<String>
)

object GeminiFreeTierModelPolicy {
    const val FLASH_35_LITE = "gemini-3.5-flash-lite"
    const val FLASH_31_LITE = "gemini-3.1-flash-lite"

    /** Ordered preference list. Duplicate selections across slots are explicitly valid. */
    val allowedModelIds: List<String> = listOf(FLASH_35_LITE, FLASH_31_LITE)

    fun isAllowed(modelId: String): Boolean = modelId in allowedModelIds

    fun requireAllowedModel(modelId: String) {
        require(isAllowed(modelId)) {
            "Only reviewed Gemini Free Tier models can be selected."
        }
    }

    fun choose(candidates: List<GeminiAvailableModel>, previousSelection: String? = null): GeminiAvailableModel? {
        val allowed = candidates.filter { isAllowed(it.id) }.distinctBy { it.id }
        previousSelection?.let { selected -> allowed.firstOrNull { it.id == selected }?.let { return it } }
        return allowed.minByOrNull { candidate ->
            allowedModelIds.indexOf(candidate.id).takeIf { it >= 0 } ?: Int.MAX_VALUE
        }
    }
}

class GeminiModelCatalogClient(
    private val connectTimeoutMs: Int = 12_000,
    private val readTimeoutMs: Int = 18_000,
    private val maximumPages: Int = 5,
    private val maximumResponseBytes: Int = 1_500_000
) {
    suspend fun discoverFreeTierModels(apiKey: String): Result<List<GeminiAvailableModel>> =
        withContext(Dispatchers.IO) {
            try {
                val secret = apiKey.trim()
                require(secret.length in 8..4096) { "Enter a valid Gemini API key." }
                val discovered = LinkedHashMap<String, GeminiAvailableModel>()
                var pageToken: String? = null
                var page = 0
                do {
                    val url = buildString {
                        append(BASE_URL)
                        append("?pageSize=100")
                        pageToken?.takeIf { it.isNotBlank() }?.let {
                            append("&pageToken=")
                            append(URLEncoder.encode(it, Charsets.UTF_8.name()))
                        }
                    }
                    val root = request(url, secret)
                    parsePage(root).forEach { model -> discovered.putIfAbsent(model.id, model) }
                    pageToken = root.optString("nextPageToken").takeIf { it.isNotBlank() }
                    page++
                } while (pageToken != null && page < maximumPages)

                val eligible = discovered.values
                    .filter { GeminiFreeTierModelPolicy.isAllowed(it.id) }
                    .sortedBy { GeminiFreeTierModelPolicy.allowedModelIds.indexOf(it.id) }
                Result.success(eligible)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Result.failure(failure)
            }
        }

    private fun request(url: String, apiKey: String): JSONObject {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            useCaches = false
            setRequestProperty("Accept", "application/json")
            setRequestProperty("x-goog-api-key", apiKey)
        }
        try {
            val status = connection.responseCode
            if (status !in 200..299) {
                val safeMessage = when (status) {
                    400, 404 -> "Google rejected the model catalogue request (HTTP $status)."
                    401 -> "Gemini API key authentication failed (401)."
                    403 -> "Gemini denied access to the model catalogue (403). Check API access and project eligibility."
                    429 -> "Gemini model catalogue rate limit reached (429). Keys from the same project share its quota."
                    in 500..599 -> "Google Gemini catalogue is temporarily unavailable (HTTP $status)."
                    else -> "Gemini catalogue request failed (HTTP $status)."
                }
                throw IllegalStateException(safeMessage)
            }
            val body = readBounded(connection.inputStream, maximumResponseBytes)
            return JSONObject(body)
        } finally {
            connection.disconnect()
        }
    }

    private fun parsePage(root: JSONObject): List<GeminiAvailableModel> {
        val models = root.optJSONArray("models") ?: JSONArray()
        return buildList {
            for (index in 0 until models.length()) {
                val entry = models.optJSONObject(index) ?: continue
                val id = entry.optString("name")
                    .removePrefix("models/")
                    .trim()
                if (!GeminiFreeTierModelPolicy.isAllowed(id)) continue
                val methods = entry.optJSONArray("supportedGenerationMethods").toStringSet()
                // A listed model must explicitly advertise text generation capability.
                if ("generateContent" !in methods) continue
                add(
                    GeminiAvailableModel(
                        id = id,
                        displayName = entry.optString("displayName").ifBlank { id }.take(160),
                        inputTokenLimit = entry.optLongOrNull("inputTokenLimit"),
                        outputTokenLimit = entry.optLongOrNull("outputTokenLimit"),
                        supportedMethods = methods
                    )
                )
            }
        }
    }

    private fun readBounded(input: java.io.InputStream, limit: Int): String {
        input.use { stream ->
            val output = ByteArrayOutputStream(minOf(limit, 32 * 1024))
            val buffer = ByteArray(8 * 1024)
            var total = 0
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                total += count
                require(total <= limit) { "Gemini model catalogue response exceeded the safety limit." }
                output.write(buffer, 0, count)
            }
            return output.toString(Charsets.UTF_8.name())
        }
    }

    private fun JSONArray?.toStringSet(): Set<String> {
        if (this == null) return emptySet()
        return buildSet {
            for (index in 0 until length()) {
                optString(index).takeIf { it.isNotBlank() }?.let(::add)
            }
        }
    }

    private fun JSONObject.optLongOrNull(name: String): Long? =
        if (has(name) && !isNull(name)) optLong(name).takeIf { it > 0L } else null

    companion object {
        private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"
    }
}
