package com.deadshot.ai.core.providers

import com.deadshot.ai.core.brain.ModelMedia
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

internal data class GeminiUploadedFileReference(
    val name: String,
    val uri: String,
    val mimeType: String
)

/** Validate the server-issued resumable session capability before sending attachment bytes. */
internal fun validateGeminiUploadSessionUrl(raw: String): URL {
    val url = URL(raw)
    require(
        url.protocol.equals("https", ignoreCase = true) &&
            url.host.equals("generativelanguage.googleapis.com", ignoreCase = true) &&
            url.port in setOf(-1, 443) &&
            url.userInfo == null &&
            url.path == "/upload/v1beta/files" &&
            url.query.orEmpty().isNotBlank() &&
            url.ref == null
    ) { "Gemini returned an upload URL outside the approved Files API origin." }
    return url
}

/** Accept only the official Gemini Files API URI; never allow model/provider output to choose a host. */
internal fun validateGeminiUploadedFileUri(raw: String): String {
    val uri = URL(raw)
    require(
        uri.protocol.equals("https", ignoreCase = true) &&
            uri.host.equals("generativelanguage.googleapis.com", ignoreCase = true) &&
            uri.port in setOf(-1, 443) &&
            uri.userInfo == null &&
            uri.path.matches(Regex("^/v1beta/files/[a-z0-9-]{1,40}$")) &&
            uri.query == null &&
            uri.ref == null
    ) { "Gemini returned a file URI outside the approved Files API origin." }
    return raw
}

internal fun expectedGeminiUploadStatus(isFinalChunk: Boolean): String =
    if (isFinalChunk) "final" else "active"

internal fun isGeminiUploadChunkAccepted(
    uploadStatus: String?,
    isFinalChunk: Boolean
): Boolean =
    uploadStatus.equals(expectedGeminiUploadStatus(isFinalChunk), ignoreCase = true)

internal fun shouldRetryGeminiUploadChunk(
    uploadStatus: String?,
    attempt: Int,
    maximumAttempts: Int
): Boolean {
    require(maximumAttempts > 0) { "Maximum upload attempts must be positive." }
    require(attempt in 0 until maximumAttempts) { "Upload attempt is outside its configured retry range." }
    return uploadStatus.isNullOrBlank() && attempt < maximumAttempts - 1
}

/**
 * Streaming, resumable upload adapter for Gemini Files API.
 *
 * Source media remains in app-private storage. Upload chunks are streamed from disk using a
 * fixed-size buffer; the entire attachment is never copied into a ByteArray. File API objects
 * are temporary (Google documents a 48-hour lifetime) and should be deleted immediately after
 * the corresponding Interactions request. Cleanup is best-effort because the remote object also
 * has provider-managed expiry.
 */
internal class GeminiFilesApiClient(
    private val connectTimeoutMs: Int = 15_000,
    private val readTimeoutMs: Int = 120_000,
    private val pollIntervalMs: Long = 1_000L,
    private val processingTimeoutMs: Long = 120_000L
) {
    suspend fun upload(media: ModelMedia, apiKey: String): GeminiUploadedFileReference {
        val source = requireNotNull(media.sourceFile) { "Gemini Files API requires a file-backed media attachment." }
            .canonicalFile
        require(apiKey.isNotBlank()) { "Gemini API credential is missing." }
        require(source.isFile && source.canRead()) { "The private attachment file is unavailable." }
        val declaredLength = media.sourceSizeBytes
        require(declaredLength > 0L && source.length() == declaredLength) {
            "The private attachment size changed before upload."
        }
        val expectedHash = requireNotNull(media.sourceSha256)
            .lowercase()
        require(expectedHash.matches(SHA256_PATTERN)) { "The private attachment SHA-256 is invalid." }

        val sessionUrl = beginResumableUpload(
            apiKey = apiKey,
            displayName = media.displayName,
            mimeType = media.mimeType,
            sizeBytes = declaredLength
        )

        var createdFileName: String? = null
        try {
            val transfer = streamUpload(
                sessionUrl = sessionUrl,
                source = source,
                sizeBytes = declaredLength,
                onFinalized = { name -> createdFileName = name }
            )
            createdFileName = transfer.name
            require(transfer.sourceLengthMatches) {
                "Private attachment changed size while Gemini was receiving it."
            }
            require(transfer.sha256.equals(expectedHash, ignoreCase = true)) {
                "Private attachment SHA-256 changed during Gemini upload; remote file was rejected."
            }
            require(transfer.mimeType.equals(media.mimeType, ignoreCase = true)) {
                "Gemini Files API returned a MIME type different from the selected attachment."
            }
            val uploaded = GeminiUploadedFileReference(
                name = transfer.name,
                uri = validateGeminiUploadedFileUri(transfer.uri),
                mimeType = transfer.mimeType
            )
            awaitActive(uploaded, apiKey)
            return uploaded
        } catch (cancelled: CancellationException) {
            createdFileName?.let { name ->
                withContext(NonCancellable) { runCatching { delete(name, apiKey) } }
            }
            throw cancelled
        } catch (failure: Exception) {
            createdFileName?.let { name ->
                withContext(NonCancellable) { runCatching { delete(name, apiKey) } }
            }
            throw failure
        }
    }

    suspend fun delete(fileName: String, apiKey: String): Boolean {
        require(FILE_NAME_PATTERN.matches(fileName)) { "Gemini Files API returned an invalid file identifier." }
        val connection = open("$FILES_BASE_URL/$fileName", "DELETE", apiKey)
        try {
            val status = connection.responseCode
            if (status == HttpURLConnection.HTTP_NOT_FOUND) return true
            if (status !in 200..299) {
                throw httpFailure(connection, status, "Gemini could not delete the temporary uploaded file.")
            }
            connection.inputStream?.use { drainBounded(it, MAX_RESPONSE_BYTES) }
            return true
        } finally {
            connection.disconnect()
        }
    }

    private fun beginResumableUpload(
        apiKey: String,
        displayName: String,
        mimeType: String,
        sizeBytes: Long
    ): URL {
        val connection = open(UPLOAD_BASE_URL, "POST", apiKey).apply {
            doOutput = true
            setRequestProperty("X-Goog-Upload-Protocol", "resumable")
            setRequestProperty("X-Goog-Upload-Command", "start")
            setRequestProperty("X-Goog-Upload-Header-Content-Length", sizeBytes.toString())
            setRequestProperty("X-Goog-Upload-Header-Content-Type", mimeType)
            setRequestProperty("Content-Type", "application/json")
        }
        try {
            val body = JSONObject().put(
                "file",
                JSONObject().put("display_name", displayName.take(MAX_DISPLAY_NAME_CHARS))
            ).toString().toByteArray(Charsets.UTF_8)
            connection.setFixedLengthStreamingMode(body.size)
            connection.outputStream.use { output -> output.write(body) }
            val status = connection.responseCode
            if (status !in 200..299) {
                throw httpFailure(connection, status, "Gemini could not start a resumable file upload.")
            }
            val rawSessionUrl = connection.getHeaderField("X-Goog-Upload-URL")
                ?: throw IOException("Gemini Files API did not return an upload session URL.")
            return validateUploadSessionUrl(rawSessionUrl)
        } finally {
            connection.disconnect()
        }
    }

    private data class CompletedUpload(
        val name: String,
        val uri: String,
        val mimeType: String,
        val sha256: String,
        val sourceLengthMatches: Boolean
    )

    private suspend fun streamUpload(
        sessionUrl: URL,
        source: File,
        sizeBytes: Long,
        onFinalized: (String) -> Unit
    ): CompletedUpload {
        val digest = MessageDigest.getInstance("SHA-256")
        var offset = 0L
        var finalized: GeminiUploadedFileReference? = null

        while (offset < sizeBytes) {
            currentCoroutineContext().ensureActive()
            val chunkLength = minOf(UPLOAD_CHUNK_BYTES.toLong(), sizeBytes - offset).toInt()
            val isFinalChunk = offset + chunkLength == sizeBytes
            var accepted = false

            for (attempt in 0 until MAX_CHUNK_UPLOAD_ATTEMPTS) {
                currentCoroutineContext().ensureActive()
                var retryMissingStatus = false
                var finalResponse: JSONObject? = null
                val connection = (sessionUrl.openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    requestMethod = "POST"
                    connectTimeout = connectTimeoutMs
                    readTimeout = readTimeoutMs
                    doOutput = true
                    useCaches = false
                    // setFixedLengthStreamingMode supplies Content-Length; setting this
                    // restricted header manually can be rejected by Android HttpURLConnection.
                    setFixedLengthStreamingMode(chunkLength.toLong())
                    setRequestProperty("X-Goog-Upload-Offset", offset.toString())
                    setRequestProperty(
                        "X-Goog-Upload-Command",
                        if (isFinalChunk) "upload, finalize" else "upload"
                    )
                }

                try {
                    FileInputStream(source).use { input ->
                        input.channel.position(offset)
                        connection.outputStream.use { output ->
                            val buffer = ByteArray(COPY_BUFFER_BYTES)
                            var remaining = chunkLength
                            while (remaining > 0) {
                                currentCoroutineContext().ensureActive()
                                val count = input.read(buffer, 0, minOf(buffer.size, remaining))
                                if (count < 0) {
                                    throw IOException("Private attachment ended before the declared upload size.")
                                }
                                if (count == 0) continue
                                output.write(buffer, 0, count)
                                remaining -= count
                            }
                            output.flush()
                        }
                    }

                    val httpStatus = connection.responseCode
                    val uploadStatus = connection.getHeaderField("X-Goog-Upload-Status").orEmpty()
                    if (uploadStatus.isBlank()) {
                        // Match the official Google GenAI client behaviour: transient upload
                        // responses without an upload-status header are retried at the same
                        // offset, with bounded exponential backoff.
                        if (!shouldRetryGeminiUploadChunk(uploadStatus, attempt, MAX_CHUNK_UPLOAD_ATTEMPTS)) {
                            throw httpFailure(
                                connection,
                                httpStatus,
                                "Gemini did not confirm the resumable upload chunk."
                            )
                        }
                        retryMissingStatus = true
                    } else {
                        if (httpStatus !in 200..299) {
                            throw httpFailure(
                                connection,
                                httpStatus,
                                "Gemini rejected a resumable file-upload chunk."
                            )
                        }
                        val expectedStatus = expectedGeminiUploadStatus(isFinalChunk)
                        require(isGeminiUploadChunkAccepted(uploadStatus, isFinalChunk)) {
                            "Gemini returned upload status '$uploadStatus'; expected '$expectedStatus'."
                        }
                        if (isFinalChunk) {
                            finalResponse = JSONObject(
                                readBounded(connection.inputStream, MAX_RESPONSE_BYTES)
                            )
                        }
                        accepted = true
                    }
                } finally {
                    connection.disconnect()
                }

                if (retryMissingStatus) {
                    delay(INITIAL_CHUNK_RETRY_DELAY_MS * (1L shl attempt))
                    continue
                }

                if (accepted) {
                    // Hash a chunk only after the service confirms its offset. A retry must
                    // never hash the same bytes twice or corrupt the final SHA-256 digest.
                    updateDigestRange(source, offset, chunkLength, digest)
                    offset += chunkLength
                    if (isFinalChunk) {
                        val file = finalResponse?.optJSONObject("file")
                            ?: throw IOException("Gemini Files API finalization response did not contain a file.")
                        finalized = parseUploadedFile(file)
                        // Persist the remote identifier in the caller before any subsequent
                        // cancellable work so the caller's finally path can delete the file.
                        onFinalized(requireNotNull(finalized).name)
                    }
                    break
                }
            }

            if (!accepted) {
                throw IOException("Gemini did not accept the media upload chunk.")
            }
        }

        val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
        val uploaded = requireNotNull(finalized) { "Gemini Files API did not finalize the uploaded file." }
        return CompletedUpload(
            name = uploaded.name,
            uri = uploaded.uri,
            mimeType = uploaded.mimeType,
            sha256 = actualHash,
            sourceLengthMatches = source.isFile && source.length() == sizeBytes
        )
    }

    private suspend fun updateDigestRange(
        source: File,
        offset: Long,
        length: Int,
        digest: MessageDigest
    ) {
        FileInputStream(source).use { input ->
            input.channel.position(offset)
            val buffer = ByteArray(COPY_BUFFER_BYTES)
            var remaining = length
            while (remaining > 0) {
                currentCoroutineContext().ensureActive()
                val count = input.read(buffer, 0, minOf(buffer.size, remaining))
                if (count < 0) throw IOException("Private attachment changed while verifying uploaded bytes.")
                if (count == 0) continue
                digest.update(buffer, 0, count)
                remaining -= count
            }
        }
    }

    private suspend fun awaitActive(
        uploaded: GeminiUploadedFileReference,
        apiKey: String
    ) {
        val deadline = System.currentTimeMillis() + processingTimeoutMs
        while (true) {
            currentCoroutineContext().ensureActive()
            val file = getFile(uploaded.name, apiKey)
            when (file.optString("state").uppercase()) {
                "ACTIVE" -> {
                    val responseUri = file.optString("uri").takeIf { it.isNotBlank() && it != "null" }
                    require(responseUri == uploaded.uri) {
                        "Gemini file URI changed while processing; refusing to send an unverified reference."
                    }
                    return
                }
                "PROCESSING" -> Unit
                "FAILED" -> {
                    val reason = file.optJSONObject("error")?.optString("message")
                        ?.takeIf { it.isNotBlank() && it != "null" }
                        ?.take(200)
                    throw IOException(reason ?: "Gemini could not process the uploaded media.")
                }
                else -> throw IOException("Gemini returned an unknown uploaded-file processing state.")
            }
            if (System.currentTimeMillis() >= deadline) {
                throw IOException("Gemini media processing did not become ACTIVE before the processing timeout.")
            }
            delay(pollIntervalMs)
        }
    }

    private suspend fun getFile(fileName: String, apiKey: String): JSONObject {
        require(FILE_NAME_PATTERN.matches(fileName)) { "Gemini Files API returned an invalid file identifier." }
        val connection = open("$FILES_BASE_URL/$fileName", "GET", apiKey)
        try {
            val status = connection.responseCode
            if (status !in 200..299) {
                throw httpFailure(connection, status, "Gemini could not verify the uploaded file state.")
            }
            return JSONObject(readBounded(connection.inputStream, MAX_RESPONSE_BYTES))
        } finally {
            connection.disconnect()
        }
    }

    private fun parseUploadedFile(file: JSONObject): GeminiUploadedFileReference {
        val name = file.optString("name")
        require(FILE_NAME_PATTERN.matches(name)) { "Gemini Files API returned an invalid file name." }
        val uri = file.optString("uri")
        val mimeType = file.optString("mimeType").lowercase()
        require(uri.isNotBlank() && uri != "null" && mimeType.isNotBlank() && mimeType != "null") {
            "Gemini Files API omitted the uploaded file URI or MIME type."
        }
        // URI origin validation occurs only after the resource name has been retained so a
        // malformed server response can still trigger best-effort deletion of the created file.
        return GeminiUploadedFileReference(name, uri, mimeType)
    }

    private fun open(rawUrl: String, method: String, apiKey: String): HttpURLConnection =
        (URL(rawUrl).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            requestMethod = method
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            useCaches = false
            setRequestProperty("x-goog-api-key", apiKey)
            setRequestProperty("Accept", "application/json")
        }

    private fun validateUploadSessionUrl(raw: String): URL =
        validateGeminiUploadSessionUrl(raw)

    private fun validateFileUri(raw: String) {
        validateGeminiUploadedFileUri(raw)
    }

    private fun httpFailure(
        connection: HttpURLConnection,
        status: Int,
        fallback: String
    ): IOException {
        val stream = connection.errorStream
        val detail = if (stream == null) "" else runCatching {
            readBounded(stream, MAX_ERROR_BYTES)
        }.getOrDefault("")
        val message = runCatching {
            JSONObject(detail).optJSONObject("error")?.optString("message")
        }.getOrNull()?.takeIf { it.isNotBlank() && it != "null" }?.take(200)
        return IOException(message ?: "$fallback (HTTP $status).")
    }

    private fun readBounded(stream: java.io.InputStream, maximumBytes: Int): String =
        stream.use { input -> String(drainBounded(input, maximumBytes), Charsets.UTF_8) }

    private fun drainBounded(stream: java.io.InputStream, maximumBytes: Int): ByteArray =
        stream.use { input ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(COPY_BUFFER_BYTES)
            var total = 0
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                if (total > maximumBytes) throw IOException("Gemini Files API response exceeded its safe metadata budget.")
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        }

    private companion object {
        const val UPLOAD_BASE_URL = "https://generativelanguage.googleapis.com/upload/v1beta/files"
        const val FILES_BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
        const val UPLOAD_CHUNK_BYTES = 8 * 1024 * 1024
        const val COPY_BUFFER_BYTES = 64 * 1024
        const val MAX_CHUNK_UPLOAD_ATTEMPTS = 3
        const val INITIAL_CHUNK_RETRY_DELAY_MS = 1_000L
        const val MAX_RESPONSE_BYTES = 128 * 1024
        const val MAX_ERROR_BYTES = 16 * 1024
        const val MAX_DISPLAY_NAME_CHARS = 180
        val FILE_NAME_PATTERN = Regex("^files/[a-z0-9-]{1,40}$")
        val SHA256_PATTERN = Regex("^[a-f0-9]{64}$")
    }
}
