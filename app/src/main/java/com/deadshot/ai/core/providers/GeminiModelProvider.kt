package com.deadshot.ai.core.providers

import android.util.Base64
import com.deadshot.ai.core.brain.BrainGroup
import com.deadshot.ai.core.brain.GroupAwareModelProvider
import com.deadshot.ai.core.brain.ModelProvider
import com.deadshot.ai.core.brain.ModelRequest
import com.deadshot.ai.core.brain.ModelMedia
import com.deadshot.ai.core.brain.ModelResponse
import com.deadshot.ai.core.brain.ProviderFamily
import com.deadshot.ai.core.brain.ProviderPurpose
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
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
 * One stateless Interactions API adapter per Gemini key.
 *
 * Each slot owns its routing identity and request lock. Credentials are resolved from the
 * Android Keystore vault at call time and are never copied into preferences or logs.
 * No provider-side conversation history is retained: store=false is always sent.
 */
private data class ProviderCompletion(
    val text: String,
    val inputTokens: Long? = null,
    val outputTokens: Long? = null
)

/**
 * Read one SSE line without allowing BufferedReader.readLine() to allocate an unbounded
 * String for a malformed or unexpectedly large provider event.
 */
internal fun readBoundedSseLine(
    reader: BufferedReader,
    maximumChars: Int,
    httpStatus: Int?
): String? {
    require(maximumChars > 0) { "SSE line budget must be positive." }
    val line = StringBuilder(minOf(maximumChars, 4_096))
    while (true) {
        val next = reader.read()
        if (next < 0) {
            return if (line.isEmpty()) null else line.toString().removeSuffix("\r")
        }
        if (next == '\n'.code) return line.toString().removeSuffix("\r")
        if (line.length >= maximumChars) {
            throw ProviderRequestException(
                ProviderFailureType.INVALID_RESPONSE,
                httpStatus,
                "Gemini interaction stream line exceeded the current Android memory budget."
            )
        }
        line.append(next.toChar())
    }
}

/**
 * Validates the Interactions API SSE lifecycle. A clean socket EOF is not a successful
 * response: only interaction.completed commits the accumulated text as a complete turn.
 */
internal class GeminiStreamState(
    private val maximumTextChars: Long
) {
    private val accumulated = StringBuilder()
    var inputTokens: Long? = null
        private set
    var outputTokens: Long? = null
        private set
    var completed: Boolean = false
        private set
    val text: String get() = accumulated.toString()

    fun accept(json: JSONObject, httpStatus: Int?): String? {
        val eventType = json.optString("event_type")
        if (completed && eventType != "interaction.completed") {
            throw ProviderRequestException(
                ProviderFailureType.INVALID_RESPONSE, httpStatus,
                "Gemini emitted data after interaction completion."
            )
        }
        extractTokenCount(json, INPUT_TOKEN_FIELDS)?.let { inputTokens = it }
        extractTokenCount(json, OUTPUT_TOKEN_FIELDS)?.let { outputTokens = it }

        when (eventType) {
            "error" -> {
                throw failureFromError(
                    json.optJSONObject("error"),
                    "Gemini Interactions stream returned an error event.",
                    httpStatus
                )
            }
            "interaction.status_update" -> {
                val status = json.optString("status").lowercase()
                if (status in TERMINAL_FAILURE_STATUSES) {
                    throw ProviderRequestException(
                        ProviderFailureType.INVALID_RESPONSE,
                        httpStatus,
                        "Gemini interaction ended with status $status."
                    )
                }
            }
            "step.delta" -> {
                val delta = json.optJSONObject("delta") ?: return null
                if (delta.optString("type") != "text") return null
                val chunk = delta.optString("text").takeIf { it != "null" }.orEmpty()
                if (chunk.isBlank()) return null
                if (accumulated.length.toLong() + chunk.length > maximumTextChars) {
                    throw ProviderRequestException(
                        ProviderFailureType.INVALID_RESPONSE,
                        httpStatus,
                        "Gemini response exceeded the current Android heap budget."
                    )
                }
                accumulated.append(chunk)
                return chunk
            }
            "interaction.completed" -> {
                if (completed) {
                    throw ProviderRequestException(
                        ProviderFailureType.INVALID_RESPONSE, httpStatus,
                        "Gemini emitted duplicate interaction completion events."
                    )
                }
                val interaction = json.optJSONObject("interaction")
                    ?: throw ProviderRequestException(
                        ProviderFailureType.INVALID_RESPONSE, httpStatus,
                        "Gemini completion event did not include its interaction."
                    )
                val status = interaction.optString("status").lowercase()
                if (status in TERMINAL_FAILURE_STATUSES) {
                    val errors = interaction.optJSONArray("errors")
                    val firstError = errors?.optJSONObject(0)
                    throw failureFromError(
                        firstError,
                        "Gemini interaction completed with terminal status $status.",
                        httpStatus
                    )
                }
                completed = true
            }
        }
        return null
    }

    fun requireCompleted(httpStatus: Int?) {
        if (!completed) {
            throw ProviderRequestException(
                ProviderFailureType.INVALID_RESPONSE, httpStatus,
                "Gemini stream ended before interaction.completed; partial output was discarded."
            )
        }
    }

    private fun failureFromError(
        error: JSONObject?,
        fallbackMessage: String,
        httpStatus: Int?
    ): ProviderRequestException {
        val rawCode = error?.optString("code")
            ?.takeIf { it.isNotBlank() && it != "null" }
            .orEmpty()
        // Google may encode the error kind as a URI; normalize its final segment.
        val code = rawCode.substringAfterLast('/').lowercase()
            .replace('-', '_')
            .replace('.', '_')
        val type = when (code) {
            "" -> ProviderFailureType.INVALID_RESPONSE
            "invalid_request", "invalid_argument" -> ProviderFailureType.INVALID_REQUEST
            "unauthenticated", "invalid_api_key", "api_key_invalid" ->
                ProviderFailureType.INVALID_CREDENTIAL
            "permission_denied" -> ProviderFailureType.PERMISSION_DENIED
            "billing_disabled", "quota_exceeded", "payment_required" ->
                ProviderFailureType.BILLING_OR_QUOTA
            "resource_exhausted", "rate_limit_exceeded", "too_many_requests" ->
                ProviderFailureType.RATE_LIMITED
            "unavailable", "deadline_exceeded", "timeout", "network_error" ->
                ProviderFailureType.TRANSIENT_NETWORK
            "internal", "internal_error", "api_error", "server_error" ->
                ProviderFailureType.SERVER_ERROR
            else -> ProviderFailureType.UNKNOWN
        }
        val message = error?.optString("message")
            ?.takeIf { it.isNotBlank() && it != "null" }
            ?.take(240)
            ?: fallbackMessage
        return ProviderRequestException(type, httpStatus, message)
    }

    private fun extractTokenCount(json: JSONObject, fields: List<String>): Long? {
        val usage = json.optJSONObject("usage")
            ?: json.optJSONObject("usage_metadata")
            ?: json.optJSONObject("usageMetadata")
            ?: json.optJSONObject("interaction")?.optJSONObject("usage")
            ?: json
        for (field in fields) {
            val value = usage.optLong(field, -1L)
            if (value >= 0L) return value
        }
        return null
    }

    private companion object {
        val INPUT_TOKEN_FIELDS = listOf(
            "total_input_tokens", "input_tokens", "prompt_tokens", "promptTokenCount"
        )
        val OUTPUT_TOKEN_FIELDS = listOf(
            "total_output_tokens", "output_tokens", "completion_tokens", "candidatesTokenCount"
        )
        val TERMINAL_FAILURE_STATUSES = setOf("failed", "cancelled", "incomplete")
    }
}

private val GEMINI_IMAGE_INPUT_MIME_TYPES = setOf(
    "image/jpeg", "image/png", "image/webp", "image/heic", "image/heif"
)
private val GEMINI_AUDIO_INPUT_MIME_TYPES = setOf(
    "audio/wav", "audio/mpeg", "audio/mp3", "audio/aac", "audio/x-aac",
    "audio/flac", "audio/ogg", "audio/mp4", "audio/m4a", "audio/mpga"
)
private val GEMINI_VIDEO_INPUT_MIME_TYPES = setOf(
    "video/mp4", "video/mpeg", "video/mpegs", "video/mpg", "video/mov",
    "video/quicktime", "video/avi", "video/x-flv", "video/webm",
    "video/wmv", "video/3gpp", "video/mpegps"
)

/** Exact input modality gate for the reviewed Gemini multimodal model set. */
internal fun isGeminiMediaMimeSupported(
    mimeType: String,
    multimodalEnabled: Boolean,
    imagesEnabled: Boolean
): Boolean {
    val normalized = mimeType.trim().lowercase()
    return when {
        normalized in GEMINI_IMAGE_INPUT_MIME_TYPES -> multimodalEnabled && imagesEnabled
        normalized in GEMINI_AUDIO_INPUT_MIME_TYPES ||
            normalized in GEMINI_VIDEO_INPUT_MIME_TYPES ||
            normalized == "application/pdf" -> multimodalEnabled
        else -> false
    }
}

internal fun buildGeminiMediaContentBlock(
    media: ModelMedia,
    uploaded: GeminiUploadedFileReference?
): JSONObject {
    val part = JSONObject()
        .put("type", media.interactionType)
        .put("mime_type", media.mimeType)
    if (uploaded != null) {
        require(uploaded.mimeType.equals(media.mimeType, ignoreCase = true)) {
            "Uploaded media MIME type does not match the private attachment."
        }
        validateGeminiUploadedFileUri(uploaded.uri)
        part.put("uri", uploaded.uri)
    } else {
        check(!media.isFileBacked) {
            "A file-backed attachment was not uploaded; refusing to serialize an empty media payload."
        }
        part.put("data", Base64.encodeToString(media.bytes, Base64.NO_WRAP))
    }
    if (media.interactionType == "video") {
        // Ask the Interactions API to analyse sampled video frames and its audio transcript.
        // The source video remains file-backed; provider-side modality limits still apply.
        part.put(
            "processing",
            JSONObject()
                .put("type", "static")
                .put("fps", 1.0)
                .put("content_layers", JSONArray().put("frames").put("transcript"))
        )
    }
    return part
}

class GeminiModelProvider(
    override val id: String,
    private val apiKey: suspend () -> String?,
    private val configuration: UnifiedProviderConfiguration
) : ModelProvider, GroupAwareModelProvider, StreamingModelProvider {
    override val family: ProviderFamily = ProviderFamily.GEMINI
    override val endpointOrigin: String = "generativelanguage.googleapis.com"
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

    private val multimodalModelEnabled: Boolean
        get() = definition.supportsMultimodalByDefault &&
            configuration.modelId(id) in MULTIMODAL_MODEL_IDS

    override val supportsImages: Boolean
        get() = multimodalModelEnabled && configuration.allowsImageData(id)

    override fun supportsMedia(mimeType: String): Boolean =
        mimeType in ModelMedia.SUPPORTED_MIME_TYPES &&
            isGeminiMediaMimeSupported(
                mimeType = mimeType,
                multimodalEnabled = multimodalModelEnabled,
                imagesEnabled = supportsImages
            )

    override val isLocal: Boolean = false

    override val isReady: Boolean
        get() = configuration.isEnabled(id) &&
            configuration.hasDiscoveredModel(id) &&
            GeminiFreeTierModelPolicy.isAllowed(configuration.modelId(id)) &&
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
            "Gemini slot is disabled, has no stored key, or has an invalid model ID."
        }
        require(request.image == null || supportsImages) {
            "The selected Gemini model does not support image input."
        }
        val unsupportedMedia = request.media.map { it.mimeType }.distinct().filterNot(::supportsMedia)
        require(unsupportedMedia.isEmpty()) {
            "The selected Gemini model does not support attachment type(s): " + unsupportedMedia.joinToString()
        }
        val inlineMediaBytes = request.media
            .filterNot { it.isFileBacked }
            .sumOf { it.bytes.size.toLong() } +
            (request.image?.bytes?.size?.toLong() ?: 0L)
        val mediaBufferBudget = ProviderResponseMemoryBudget.maximumBufferedResponseBytes() / 2L
        require(inlineMediaBytes <= mediaBufferBudget) {
            "Combined media attachments exceed the current Android serialization memory budget."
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
            val filesApi = GeminiFilesApiClient()
            val uploadedMedia = linkedMapOf<Int, GeminiUploadedFileReference>()
            var connection: HttpURLConnection? = null
            try {
                // Large media remains on disk and is uploaded in bounded resumable chunks.
                // No attachment bytes are accumulated into one request-sized ByteArray.
                request.media.forEachIndexed { index, media ->
                    if (media.isFileBacked) {
                        uploadedMedia[index] = filesApi.upload(media, secret)
                    }
                }

                connection = URL("$BASE_URL/interactions").openConnection() as HttpURLConnection
                connection.requestMethod = "POST"
                connection.connectTimeout = CONNECT_TIMEOUT_MS
                connection.readTimeout = INFERENCE_READ_TIMEOUT_MS
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setRequestProperty("x-goog-api-key", secret)

                val payload = buildRequestBody(request, model, streaming, uploadedMedia)
                    .toString()
                    .toByteArray(Charsets.UTF_8)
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
                    ProviderCompletion(
                        text = extractOutputText(body),
                        inputTokens = extractTokenCount(body, INPUT_TOKEN_FIELDS),
                        outputTokens = extractTokenCount(body, OUTPUT_TOKEN_FIELDS)
                    )
                }
                if (completion.text.isBlank()) {
                    throw ProviderRequestException(
                        ProviderFailureType.INVALID_RESPONSE, status,
                        "Gemini Interactions API returned no text output."
                    )
                }
                ModelResponse(
                    text = completion.text,
                    providerId = id,
                    inputTokens = completion.inputTokens,
                    outputTokens = completion.outputTokens
                )
            } finally {
                connection?.disconnect()
                // The Files API is temporary storage. Delete every uploaded object after
                // inference, including cancellation and provider failure paths.
                withContext(NonCancellable + Dispatchers.IO) {
                    uploadedMedia.values.forEach { uploaded ->
                        runCatching { filesApi.delete(uploaded.name, secret) }
                    }
                }
            }
        }
    }

    private fun buildRequestBody(
        request: ModelRequest,
        model: String,
        streaming: Boolean,
        uploadedMedia: Map<Int, GeminiUploadedFileReference> = emptyMap()
    ): JSONObject {
        val content = JSONArray()
            .put(JSONObject().put("type", "text").put("text", request.prompt))
        request.image?.let { image ->
            content.put(
                JSONObject()
                    .put("type", "image")
                    .put("data", Base64.encodeToString(image.bytes, Base64.NO_WRAP))
                    .put("mime_type", image.mimeType)
            )
        }
        request.media.forEachIndexed { index, media ->
            content.put(buildGeminiMediaContentBlock(media, uploadedMedia[index]))
        }
        val payload = JSONObject()
            .put("model", model)
            .put("store", false)
            .put("input", JSONArray().put(
                JSONObject()
                    .put("type", "user_input")
                    .put("content", content)
            ))
            .put("stream", streaming)
        // Keep the slot's tuned thinking budget only while its documented default model
        // is selected. Custom model IDs use the provider's own default to avoid invalid levels.
        if (model == definition.defaultModel) {
            payload.put(
                "generation_config",
                JSONObject().put("thinking_level", definition.defaultThinkingLevel)
            )
        }
        return payload
    }

    private suspend fun readSse(
        connection: HttpURLConnection,
        onText: suspend (String) -> Unit
    ): ProviderCompletion {
        val state = GeminiStreamState(
            maximumTextChars = ProviderResponseMemoryBudget.maximumBufferedResponseBytes() / 2L
        )
        val maximumLineChars = (ProviderResponseMemoryBudget.maximumBufferedResponseBytes() / 2L)
            .coerceAtMost(Int.MAX_VALUE.toLong())
            .toInt()
            .coerceAtLeast(1)
        BufferedReader(InputStreamReader(connection.inputStream, Charsets.UTF_8)).use { reader ->
            while (true) {
                val line = readBoundedSseLine(reader, maximumLineChars, connection.responseCode) ?: break
                if (!line.startsWith("data:")) continue
                val data = line.substringAfter("data:").trim()
                if (data.isBlank() || data == "[DONE]") continue
                val json = try {
                    JSONObject(data)
                } catch (_: Exception) {
                    throw ProviderRequestException(
                        ProviderFailureType.INVALID_RESPONSE, connection.responseCode,
                        "Gemini interaction stream contained invalid JSON."
                    )
                }
                val chunk = state.accept(json, connection.responseCode)
                if (!chunk.isNullOrEmpty()) onText(chunk)
            }
        }
        state.requireCompleted(connection.responseCode)
        return ProviderCompletion(
            text = state.text,
            inputTokens = state.inputTokens,
            outputTokens = state.outputTokens
        )
    }

    private fun extractTokenCount(json: JSONObject, fieldNames: List<String>): Long? {
        val usage = json.optJSONObject("usage")
            ?: json.optJSONObject("usage_metadata")
            ?: json.optJSONObject("usageMetadata")
            ?: json
        for (field in fieldNames) {
            val value = usage.optLong(field, -1L)
            if (value >= 0L) return value
        }
        return null
    }

    private fun extractOutputText(interaction: JSONObject): String {
        val steps = interaction.optJSONArray("steps") ?: return ""
        return buildString {
            for (index in 0 until steps.length()) {
                val step = steps.optJSONObject(index) ?: continue
                if (step.optString("type") != "model_output") continue
                val blocks = step.optJSONArray("content") ?: continue
                for (blockIndex in 0 until blocks.length()) {
                    val block = blocks.optJSONObject(blockIndex) ?: continue
                    if (block.optString("type") == "text") {
                        append(block.optString("text").takeIf { it != "null" }.orEmpty())
                    }
                }
            }
        }
    }

    private fun mapHttpFailure(status: Int, body: String, retryAfter: String?): ProviderRequestException {
        val message = runCatching {
            JSONObject(body).optJSONObject("error")?.optString("message")
        }.getOrNull()?.takeIf { it.isNotBlank() && it != "null" }
            ?.take(240) ?: "Gemini Interactions request failed with HTTP $status."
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
        const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
        // Only free-tier models whose current modality documentation has been reviewed
        // may receive image/audio/video/PDF input. Unknown custom IDs remain text-only.
        val MULTIMODAL_MODEL_IDS = setOf(
            "gemini-3.5-flash-lite",
            "gemini-3.1-flash-lite"
        )
        const val CONNECT_TIMEOUT_MS = 12_000
        // Per-read idle timeout, not a total generation or output-length cap.
        const val INFERENCE_READ_TIMEOUT_MS = 5 * 60 * 1000
        const val MAX_ERROR_BYTES = 16_384
        val INPUT_TOKEN_FIELDS = listOf("total_input_tokens", "input_tokens", "prompt_tokens", "promptTokenCount")
        val OUTPUT_TOKEN_FIELDS = listOf("total_output_tokens", "output_tokens", "completion_tokens", "candidatesTokenCount")
        val MODEL_ID = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,99}$")
    }
}
