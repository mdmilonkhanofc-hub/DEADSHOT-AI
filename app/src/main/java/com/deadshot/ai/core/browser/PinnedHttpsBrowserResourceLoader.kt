package com.deadshot.ai.core.browser

import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import com.deadshot.ai.core.mcp.PinnedDnsSslSocketFactory
import com.deadshot.ai.core.network.PublicInternetHostPolicy
import java.io.ByteArrayInputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URI
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/**
 * Read-only WebView transport that pins every HTTPS request to the exact public
 * addresses resolved and validated for that hop. WebView never receives a null
 * interception result for an HTTP(S) network request, so it cannot re-resolve the
 * hostname outside DEADSHOT's socket policy.
 *
 * POST/PUT/PATCH/DELETE/OPTIONS are deliberately blocked; this browser is a
 * read-only research surface. A document or connector workflow owns any write.
 */
internal class PinnedHttpsBrowserResourceLoader(
    private val connectTimeoutMs: Int = 12_000,
    private val readTimeoutMs: Int = 25_000,
    private val maxRedirects: Int = 5,
    private val openConnection: (URL) -> HttpsURLConnection = {
        it.openConnection(Proxy.NO_PROXY) as HttpsURLConnection
    },
    private val resolveAddresses: (String) -> List<java.net.InetAddress> = {
        PublicInternetHostPolicy.resolvePublicDnsAddresses(it)
    }
) {
    fun intercept(request: WebResourceRequest): WebResourceResponse {
        val method = request.method.uppercase()
        if (method !in READ_ONLY_METHODS) {
            return blocked(405, "Read-only browser: request method is not allowed.")
        }
        val initial = runCatching { URI(request.url.toString()) }.getOrNull()
            ?: return blocked(400, "Invalid browser URL.")
        val start = runCatching { PinnedBrowserRequestPolicy.requirePublicHttps(initial) }
            .getOrElse { return blocked(403, it.message ?: "Destination blocked by network policy.") }

        return runCatching {
            executePinned(start, request)
        }.getOrElse { failure ->
            blocked(
                if (failure is SecurityException || failure is IllegalArgumentException) 403 else 502,
                failure.message ?: "Pinned HTTPS request failed."
            )
        }
    }

    private fun executePinned(
        initial: URI,
        request: WebResourceRequest
    ): WebResourceResponse {
        var current = initial
        repeat(maxRedirects + 1) { redirectCount ->
            current = PinnedBrowserRequestPolicy.requirePublicHttps(current)
            val host = current.host ?: throw SecurityException("HTTPS request has no host.")
            val addresses = resolveAddresses(host)
            require(addresses.isNotEmpty() && addresses.all(PublicInternetHostPolicy::isPublicInternetAddress)) {
                "The destination resolved to a non-public network address."
            }

            val connection = openConnection(URL(current.toASCIIString()))
            try {
                connection.requestMethod = request.method.uppercase()
                connection.instanceFollowRedirects = false
                connection.connectTimeout = connectTimeoutMs
                connection.readTimeout = readTimeoutMs
                connection.useCaches = false
                connection.sslSocketFactory = PinnedDnsSslSocketFactory(
                    expectedHost = host,
                    addresses = addresses,
                    connectTimeoutMillis = connectTimeoutMs
                )
                forwardSafeRequestHeaders(request.requestHeaders)

                val status = connection.responseCode
                if (status in REDIRECT_STATUSES) {
                    val location = connection.getHeaderField("Location")
                        ?: throw IOException("HTTPS redirect omitted its Location header.")
                    if (redirectCount >= maxRedirects) {
                        throw IOException("The HTTPS redirect limit was exceeded.")
                    }
                    current = PinnedBrowserRequestPolicy.resolveRedirect(current, location)
                    connection.disconnect()
                    return@repeat
                }
                return toWebResourceResponse(connection, request.isForMainFrame)
            } catch (failure: Exception) {
                connection.disconnect()
                throw failure
            }
        }
        throw IOException("The HTTPS redirect limit was exceeded.")
    }

    private fun HttpsURLConnection.forwardSafeRequestHeaders(headers: Map<String, String>) {
        headers.forEach { (name, value) ->
            if (name.lowercase() in SAFE_REQUEST_HEADERS && value.length <= 4_096 &&
                value.none { it == '\\r' || it == '\\n' }
            ) {
                setRequestProperty(name, value)
            }
        }
        // Never forward Cookie, Authorization, Proxy-Authorization, Host or
        // provider credentials from WebView to a different network stack.
        setRequestProperty("Connection", "close")
    }

    private fun toWebResourceResponse(
        connection: HttpsURLConnection,
        mainFrame: Boolean
    ): WebResourceResponse {
        val status = connection.responseCode
        val contentType = connection.contentType.orEmpty()
        val mime = contentType.substringBefore(';').trim().ifBlank { "application/octet-stream" }
        val charset = Regex("(?i)charset\\s*=\\s*[\"']?([^;\"']+)")
            .find(contentType)?.groupValues?.getOrNull(1)?.trim()
        val headers = linkedMapOf<String, String>()
        connection.headerFields.forEach { (name, values) ->
            if (name != null && name.lowercase() in SAFE_RESPONSE_HEADERS && !values.isNullOrEmpty()) {
                val value = values.joinToString(", ").take(8_192)
                if (value.none { it == '\\r' || it == '\\n' }) headers[name] = value
            }
        }
        headers["Cache-Control"] = "no-store"
        if (mainFrame) {
            // Keep page scripts for DOM inspection, but disallow script-driven network
            // channels (fetch/XHR/WebSocket/EventSource) and active embedded objects.
            headers["Content-Security-Policy"] =
                "connect-src 'none'; object-src 'none'; frame-src 'none'; form-action 'none'; base-uri 'none'; worker-src 'none'"
        }
        val body = if (connection.requestMethod == "HEAD" || status == 204 || status == 304) {
            connection.disconnect()
            ByteArrayInputStream(ByteArray(0))
        } else {
            val source = if (status >= 400) connection.errorStream else connection.inputStream
            if (source == null) {
                connection.disconnect()
                ByteArrayInputStream(ByteArray(0))
            } else {
                DisconnectingInputStream(source, connection)
            }
        }
        return WebResourceResponse(
            mime,
            charset,
            status,
            reasonPhrase(status),
            headers,
            body
        )
    }

    private fun blocked(status: Int, message: String): WebResourceResponse =
        WebResourceResponse(
            "text/plain",
            "UTF-8",
            status,
            reasonPhrase(status),
            mapOf("Cache-Control" to "no-store", "X-Content-Type-Options" to "nosniff"),
            ByteArrayInputStream(message.toByteArray(Charsets.UTF_8))
        )

    private class DisconnectingInputStream(
        source: InputStream,
        private val connection: HttpsURLConnection
    ) : FilterInputStream(source) {
        override fun close() {
            try {
                super.close()
            } finally {
                connection.disconnect()
            }
        }
    }

    private fun reasonPhrase(status: Int): String = when (status) {
        200 -> "OK"
        201 -> "Created"
        202 -> "Accepted"
        204 -> "No Content"
        206 -> "Partial Content"
        301 -> "Moved Permanently"
        302 -> "Found"
        304 -> "Not Modified"
        400 -> "Bad Request"
        403 -> "Forbidden"
        404 -> "Not Found"
        405 -> "Method Not Allowed"
        408 -> "Request Timeout"
        410 -> "Gone"
        429 -> "Too Many Requests"
        in 500..599 -> "Upstream Error"
        else -> "Response"
    }

    companion object {
        private val READ_ONLY_METHODS = setOf("GET", "HEAD")
        private val REDIRECT_STATUSES = setOf(301, 302, 303, 307, 308)
        private val SAFE_REQUEST_HEADERS = setOf(
            "accept", "accept-language", "user-agent", "referer", "range"
        )
        private val SAFE_RESPONSE_HEADERS = setOf(
            "content-type", "content-length", "content-range", "accept-ranges",
            "cache-control", "etag", "last-modified", "expires", "vary",
            "access-control-allow-origin", "access-control-allow-methods",
            "access-control-allow-headers", "access-control-expose-headers"
        )
    }
}

/** Pure URI policy for initial requests and every redirect hop. */
internal object PinnedBrowserRequestPolicy {
    fun requirePublicHttps(uri: URI): URI {
        require(uri.scheme.equals("https", ignoreCase = true)) {
            "Only HTTPS browser destinations are permitted."
        }
        require(uri.userInfo == null && uri.host != null && (uri.port == -1 || uri.port == 443)) {
            "Browser URL authority is invalid. Only the standard HTTPS port 443 is permitted."
        }
        require(PublicInternetHostPolicy.isPublicInternetHost(uri.host)) {
            "Browser destination is not a public-internet host."
        }
        return uri.normalize()
    }

    fun resolveRedirect(current: URI, location: String): URI {
        require(location.isNotBlank() && location.length <= 4_096 &&
            location.none { it == '\\r' || it == '\\n' }
        ) { "Redirect Location is invalid." }
        val resolved = current.resolve(location)
        require(resolved.scheme.equals("https", ignoreCase = true)) {
            "HTTPS-to-HTTP redirect is blocked."
        }
        return requirePublicHttps(resolved)
    }

    fun isReadOnlyMethod(method: String): Boolean = method.uppercase() in setOf("GET", "HEAD")
}
