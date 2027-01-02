package com.deadshot.ai.core.plugins

import android.net.Uri
import com.deadshot.ai.core.mcp.McpOAuthPinnedConnectionBuilder
import com.deadshot.ai.core.workflow.CreatorYouTubeOAuthSession
import com.deadshot.ai.core.workflow.GoogleYouTubeOAuthSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

/** Read-only Google Drive REST client with fixed-host DNS-pinned HTTPS and bounded responses. */
class GoogleDriveApiClient(
    private val session: CreatorYouTubeOAuthSession,
    private val openPinnedConnection: (Uri) -> HttpsURLConnection = {
        McpOAuthPinnedConnectionBuilder().openConnection(it) as HttpsURLConnection
    }
) {
    suspend fun searchFiles(query: String, pageSize: Int = 20, pageToken: String? = null): JSONObject {
        require(query.isNotBlank() && query.length <= MAX_QUERY_CHARS && !query.any(Char::isISOControl)) {
            "Google Drive search query is empty or exceeds the supported limit."
        }
        require(pageSize in 1..MAX_PAGE_SIZE)
        require(pageToken == null || (pageToken.length <= MAX_PAGE_TOKEN_CHARS && !pageToken.any(Char::isISOControl))) {
            "Google Drive page token is invalid."
        }
        val escaped = query.replace("\\", "\\\\").replace("'", "\\'")
        val request = Uri.parse("$API_ROOT/files").buildUpon()
            .appendQueryParameter("q", "trashed = false and name contains '$escaped'")
            .appendQueryParameter("pageSize", pageSize.toString())
            .appendQueryParameter("orderBy", "modifiedTime desc")
            .appendQueryParameter("fields", "nextPageToken,files(id,name,mimeType,modifiedTime,size,webViewLink)")
            .apply { if (!pageToken.isNullOrBlank()) appendQueryParameter("pageToken", pageToken) }
            .build()
        return getJson(request)
    }

    suspend fun fileMetadata(fileId: String): JSONObject {
        validateFileId(fileId)
        val uri = Uri.parse("$API_ROOT/files").buildUpon()
            .appendPath(fileId)
            .appendQueryParameter("fields", "id,name,mimeType,modifiedTime,size,webViewLink")
            .build()
        return getJson(uri)
    }

    suspend fun readTextFile(fileId: String): JSONObject {
        validateFileId(fileId)
        val metadata = fileMetadata(fileId)
        val mime = metadata.optString("mimeType")
        val size = metadata.optString("size").toLongOrNull()
        if (size != null) require(size in 0..MAX_TEXT_BYTES.toLong()) {
            "The selected Drive file exceeds the bounded text extraction limit."
        }
        val googleDoc = mime == GOOGLE_DOC_MIME
        require(googleDoc || mime in SUPPORTED_TEXT_MIME_TYPES) {
            "Only plain text, CSV, Markdown, JSON, XML and Google Docs text export are supported. Binary and unsupported formats are not downloaded."
        }
        val builder = Uri.parse("$API_ROOT/files").buildUpon().appendPath(fileId)
        if (googleDoc) {
            builder.appendPath("export").appendQueryParameter("mimeType", "text/plain")
        } else {
            builder.appendQueryParameter("alt", "media")
        }
        val (bytes, contentType) = getBytes(builder.build(), MAX_TEXT_BYTES)
        require(contentType.startsWith("text/") || contentType == "application/json" || contentType == "application/xml") {
            "Google Drive returned a non-text response for the selected file."
        }
        val content = String(bytes, StandardCharsets.UTF_8)
        return JSONObject()
            .put("id", metadata.optString("id"))
            .put("name", metadata.optString("name"))
            .put("mimeType", mime)
            .put("webViewLink", metadata.optString("webViewLink"))
            .put("modifiedTime", metadata.optString("modifiedTime"))
            .put("sha256", sha256(bytes))
            .put("text", content)
            .put("untrusted", true)
    }

    private suspend fun getJson(uri: Uri): JSONObject {
        val (bytes, contentType) = getBytes(uri, MAX_JSON_BYTES)
        require(contentType == "application/json" || contentType.endsWith("+json")) {
            "Google Drive returned an unexpected content type."
        }
        return JSONObject(String(bytes, StandardCharsets.UTF_8))
    }

    private suspend fun getBytes(uri: Uri, maxBytes: Int): Pair<ByteArray, String> =
        withContext(Dispatchers.IO) {
            check(uri.scheme.equals("https", ignoreCase = true) && uri.host.equals(API_HOST, ignoreCase = true)) {
                "Google Drive requests must remain on the fixed Google API host."
            }
            check(uri.userInfo == null && uri.fragment == null) { "Google Drive request URI is invalid." }
            check(session.isConnected() && GoogleYouTubeOAuthSession.SCOPE_GOOGLE_DRIVE_READ in session.grantedScopes()) {
                "Grant Google Drive read-only OAuth consent in DEADSHOT Security before enabling this connector."
            }
            val token = session.accessToken()?.takeIf(String::isNotBlank)
                ?: error("Google access token is unavailable. Reconnect the Google account.")
            val connection = openPinnedConnection(uri).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = false
                useCaches = false
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Accept", "application/json, text/plain")
                setRequestProperty("User-Agent", "DEADSHOT-AI-Android")
            }
            try {
                val status = connection.responseCode
                require(status in 200..299) { "Google Drive API returned HTTP $status." }
                val contentType = connection.contentType.orEmpty().substringBefore(';').trim().lowercase()
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8_192)
                var total = 0
                connection.inputStream.use { input ->
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= maxBytes) { "Google Drive response exceeded the mobile size budget." }
                        output.write(buffer, 0, count)
                    }
                }
                output.toByteArray() to contentType
            } finally {
                connection.disconnect()
            }
        }

    private fun validateFileId(value: String) {
        require(value.length in 10..256 && value.matches(FILE_ID)) { "Google Drive file ID is invalid." }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    companion object {
        const val API_HOST = "www.googleapis.com"
        const val READ_SCOPE_PERMISSION = "google.drive.read"
        const val API_ROOT = "https://www.googleapis.com/drive/v3"
        const val GOOGLE_DOC_MIME = "application/vnd.google-apps.document"
        private val FILE_ID = Regex("[A-Za-z0-9_-]{10,256}")
        private val SUPPORTED_TEXT_MIME_TYPES = setOf(
            "text/plain", "text/csv", "text/markdown", "text/html",
            "application/json", "application/xml", "text/xml"
        )
        private const val MAX_QUERY_CHARS = 512
        private const val MAX_PAGE_SIZE = 25
        private const val MAX_PAGE_TOKEN_CHARS = 2_048
        private const val MAX_TEXT_BYTES = 256 * 1024
        private const val MAX_JSON_BYTES = 256 * 1024
        private const val CONNECT_TIMEOUT_MS = 12_000
        private const val READ_TIMEOUT_MS = 30_000
    }
}
