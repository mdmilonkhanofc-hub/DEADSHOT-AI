package com.deadshot.ai.core.plugins

import android.net.Uri
import com.deadshot.ai.core.mcp.McpOAuthPinnedConnectionBuilder
import com.deadshot.ai.core.network.PublicInternetHostPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import java.util.Locale
import javax.net.ssl.HttpsURLConnection

/**
 * Public, read-only app integration registry discovery. Records are untrusted publisher metadata:
 * this client never creates PluginManifest instances, connects to remotes, downloads
 * packages, launches publisher code or grants permissions.
 */
data class PublicMcpServerListing(
    val name: String,
    val title: String,
    val description: String,
    val version: String,
    val publisherNamespace: String,
    val status: String,
    val isLatest: Boolean,
    val publishedAt: String?,
    val updatedAt: String?,
    val remoteEndpoints: List<String>,
    val repositoryUrl: String?,
    val websiteUrl: String?,
    val isUntrusted: Boolean = true,
    val authorizationChecked: Boolean = false,
    val supportsManagedAuthorization: Boolean = false,
    val authorizationCheckMessage: String? = null
)

fun interface PublicMcpRegistryPageSource {
    suspend fun get(url: String): JSONObject
}

class OfficialMcpRegistryClient(
    private val pageSource: PublicMcpRegistryPageSource = PublicMcpRegistryPageSource(::fetchPage)
) {
    suspend fun discover(query: String = "", maxResults: Int = DEFAULT_MAX_RESULTS): List<PublicMcpServerListing> {
        require(maxResults in 1..MAX_RESULTS) { "Public registry result limit is outside the supported range." }
        val normalizedQuery = query.trim().take(MAX_QUERY_CHARS)
        require(query.isEmpty() || normalizedQuery.length >= MIN_SERVER_SEARCH_CHARS) {
            "App registry search requires at least three characters."
        }

        val result = linkedMapOf<String, PublicMcpServerListing>()
        var cursor: String? = null
        val seenCursors = mutableSetOf<String>()

        for (pageNumber in 0 until MAX_PAGES) {
            if (result.size >= maxResults) break
            val page = pageSource.get(buildListUrl(normalizedQuery, cursor))
            val rows = page.optJSONArray("servers") ?: JSONArray()
            require(rows.length() <= PAGE_SIZE) { "App registry returned more than one bounded page." }
            for (index in 0 until rows.length()) {
                if (result.size >= maxResults) break
                val row = rows.optJSONObject(index) ?: continue
                val listing = parseListing(row) ?: continue
                val key = listing.name.lowercase(Locale.ROOT) + ":" + listing.version
                result.putIfAbsent(key, listing)
            }
            val next = page.optJSONObject("metadata")
                ?.optString("nextCursor")
                ?.takeIf { it.isNotBlank() && it != "null" }
            if (next == null) break
            require(next.length <= MAX_CURSOR_CHARS) { "Public app registry cursor exceeds its size budget." }
            if (next == cursor || !seenCursors.add(next)) break
            cursor = next
        }
        return result.values.toList()
    }

    fun buildListUrl(query: String, cursor: String? = null): String {
        val normalizedQuery = query.trim()
        require(query.isEmpty() || normalizedQuery.length >= MIN_SERVER_SEARCH_CHARS)
        return buildString {
            append(REGISTRY_API)
            append("?limit=").append(PAGE_SIZE)
            append("&version=latest")
            if (normalizedQuery.isNotBlank()) {
                append("&search=").append(encode(normalizedQuery))
            }
            cursor?.let { append("&cursor=").append(encode(it)) }
        }
    }

    fun parseListing(row: JSONObject): PublicMcpServerListing? {
        val server = row.optJSONObject("server") ?: return null
        val metadata = row.optJSONObject("_meta")
            ?.optJSONObject(OFFICIAL_METADATA)
            ?: return null
        val status = metadata.optString("status")
        val isLatest = metadata.optBoolean("isLatest", false)
        // A latest version may be deprecated. Only active latest entries are shown.
        if (status != "active" || !isLatest) return null

        val name = server.optString("name").trim()
        val version = server.optString("version").trim()
        val description = server.optString("description").trim()
        if (!name.matches(SERVER_NAME) || version.isBlank() || version.length > MAX_VERSION_CHARS ||
            description.isBlank() || description.length > MAX_DESCRIPTION_CHARS
        ) return null

        val remotes = server.optJSONArray("remotes") ?: JSONArray()
        val endpoints = linkedSetOf<String>()
        for (index in 0 until remotes.length()) {
            val remote = remotes.optJSONObject(index) ?: continue
            val type = remote.optString("type")
            if (type != "streamable-http") continue
            val raw = remote.optString("url").trim()
            if (raw.contains('{') || raw.contains('}') || !isSafeDisplayEndpoint(raw)) continue
            endpoints += raw
            if (endpoints.size >= MAX_DISPLAY_ENDPOINTS) break
        }

        val title = server.optString("title").trim()
            .takeIf { it.isNotBlank() }
            ?: name.substringAfter('/').replace('-', ' ').replace('_', ' ')
        val repository = server.optJSONObject("repository")?.optString("url")
            ?.takeIf(::isSafeDisplayEndpoint)
        val website = server.optString("websiteUrl").takeIf(::isSafeDisplayEndpoint)

        return PublicMcpServerListing(
            name = name,
            title = title.take(100),
            description = description,
            version = version,
            publisherNamespace = name.substringBefore('/'),
            status = status,
            isLatest = isLatest,
            publishedAt = metadata.optString("publishedAt").takeIf { it.isNotBlank() && it != "null" },
            updatedAt = metadata.optString("updatedAt").takeIf { it.isNotBlank() && it != "null" },
            remoteEndpoints = endpoints.toList(),
            repositoryUrl = repository,
            websiteUrl = website
        )
    }

    private fun isSafeDisplayEndpoint(value: String): Boolean {
        val uri = runCatching { URI(value) }.getOrNull() ?: return false
        val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return false
        return uri.scheme.equals("https", ignoreCase = true) &&
            uri.userInfo == null && uri.fragment == null &&
            !host.equals(REGISTRY_HOST, ignoreCase = true) &&
            PublicInternetHostPolicy.isAllowedHttpsUrl(value)
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")

    companion object {
        const val REGISTRY_HOST = "registry.modelcontextprotocol.io"
        const val REGISTRY_API = "https://registry.modelcontextprotocol.io/v0.1/servers"
        private const val OFFICIAL_METADATA = "io.modelcontextprotocol.registry/official"
        private const val PAGE_SIZE = 100
        private const val MAX_PAGES = 3
        private const val DEFAULT_MAX_RESULTS = 150
        private const val MAX_RESULTS = 250
        private const val MAX_QUERY_CHARS = 80
        private const val MAX_CURSOR_CHARS = 2_048
        private const val MIN_SERVER_SEARCH_CHARS = 3
        private const val MAX_VERSION_CHARS = 255
        private const val MAX_DESCRIPTION_CHARS = 1_000
        private const val MAX_DISPLAY_ENDPOINTS = 3
        private val SERVER_NAME = Regex("[A-Za-z0-9.-]{1,100}/[A-Za-z0-9._-]{1,96}")

        private suspend fun fetchPage(url: String): JSONObject = withContext(Dispatchers.IO) {
            val uri = URI(url)
            require(uri.scheme == "https" && uri.host.equals(REGISTRY_HOST, ignoreCase = true) &&
                uri.userInfo == null && uri.fragment == null
            ) { "Public MCP discovery endpoint is not the official HTTPS registry host." }
            require(PublicInternetHostPolicy.isAllowedHttpsUrl(url)) {
                "Public MCP registry URL failed HTTPS/public-host policy."
            }
            val connection = McpOAuthPinnedConnectionBuilder().openConnection(Uri.parse(url)) as HttpsURLConnection
            try {
                connection.connectTimeout = CONNECT_TIMEOUT_MS
                connection.readTimeout = READ_TIMEOUT_MS
                connection.requestMethod = "GET"
                connection.instanceFollowRedirects = false
                connection.setRequestProperty("Accept", "application/json")
                connection.setRequestProperty("Accept-Encoding", "identity")
                connection.setRequestProperty("User-Agent", "DEADSHOT-AI/PluginMarketplace")
                val status = connection.responseCode
                if (status != 200) {
                    throw IOException("Official app registry returned HTTP $status.")
                }
                val length = connection.getHeaderFieldLong("Content-Length", -1L)
                require(length < 0L || length <= MAX_RESPONSE_BYTES) {
                    "Official app registry page exceeds the response size budget."
                }
                val bytes = connection.inputStream.use { input ->
                    val output = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(16 * 1024)
                    var total = 0
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        require(total <= MAX_RESPONSE_BYTES) {
                            "Official MCP Registry page exceeds the response size budget."
                        }
                        output.write(buffer, 0, read)
                    }
                    output.toByteArray()
                }
                try {
                    JSONObject(String(bytes, Charsets.UTF_8))
                } finally {
                    bytes.fill(0)
                }
            } finally {
                connection.disconnect()
            }
        }

        private const val CONNECT_TIMEOUT_MS = 8_000
        private const val READ_TIMEOUT_MS = 12_000
        private const val MAX_RESPONSE_BYTES = 1_500_000
    }
}
