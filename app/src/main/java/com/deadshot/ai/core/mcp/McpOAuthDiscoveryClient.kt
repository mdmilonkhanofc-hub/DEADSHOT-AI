package com.deadshot.ai.core.mcp

import android.net.Uri
import com.deadshot.ai.core.network.PublicInternetHostPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URI
import java.net.URL
import java.nio.charset.StandardCharsets
import javax.net.ssl.HttpsURLConnection
import net.openid.appauth.connectivity.ConnectionBuilder

internal data class McpOAuthDiscovery(
    val resource: String,
    val resourceMetadataUrl: String,
    val issuer: String,
    val authorizationEndpoint: String,
    val tokenEndpoint: String,
    val revocationEndpoint: String?,
    val scopes: List<String>,
    val clientIdMetadataDocumentSupported: Boolean,
    val authorizationResponseIssuerSupported: Boolean
)

/** HTTPS-only pinned connection builder used for OAuth discovery and AppAuth token refresh. */
internal class McpOAuthPinnedConnectionBuilder(
    private val connectTimeoutMs: Int = CONNECT_TIMEOUT_MS
) : ConnectionBuilder {
    override fun openConnection(uri: Uri): java.net.HttpURLConnection {
        val parsed = validatePublicHttpsUrl(uri.toString(), allowQuery = true)
        val host = requireNotNull(parsed.host)
        val addresses = PublicInternetHostPolicy.resolvePublicDnsAddresses(host)
        val connection = URL(uri.toString()).openConnection() as? HttpsURLConnection
            ?: throw IOException("MCP OAuth endpoints must use HTTPS.")
        connection.sslSocketFactory = PinnedDnsSslSocketFactory(host, addresses, connectTimeoutMs)
        connection.connectTimeout = connectTimeoutMs
        connection.readTimeout = READ_TIMEOUT_MS
        connection.instanceFollowRedirects = false
        connection.useCaches = false
        return connection
    }

    companion object {
        const val CONNECT_TIMEOUT_MS = 12_000
        const val READ_TIMEOUT_MS = 20_000
    }
}

/** MCP OAuth discovery following RFC 9728, RFC 8414 and OIDC Discovery. */
internal class McpOAuthDiscoveryClient {
    suspend fun discover(mcpEndpoint: String): McpOAuthDiscovery = withContext(Dispatchers.IO) {
        val resourceUri = validatePublicHttpsUrl(mcpEndpoint, allowQuery = false)
        require(resourceUri.fragment == null) { "The MCP resource URI cannot contain a fragment." }
        val resource = resourceUri.toString()

        val challenge = readUnauthorizedChallenge(resource)
        val metadataUrl = challenge.resourceMetadataUrl ?: resourceMetadataFallbacks(resourceUri)
            .firstNotNullOfOrNull { candidate -> runCatching { requestJson(candidate); candidate }.getOrNull() }
            ?: throw IOException("The MCP endpoint did not advertise Protected Resource Metadata and no RFC 9728 well-known metadata document was found.")
        val resourceMetadata = requestJson(metadataUrl)
        require(resourceMetadata.optString("resource") == resource) {
            "MCP Protected Resource Metadata identifies a different resource URI."
        }

        val authorizationServers = resourceMetadata.optJSONArray("authorization_servers")?.toStringList().orEmpty()
        require(authorizationServers.size == 1) {
            "MCP OAuth currently requires exactly one authorization server in Protected Resource Metadata."
        }
        val issuer = authorizationServers.single()
        validatePublicHttpsUrl(issuer, allowQuery = false)
        val serverMetadata = discoverAuthorizationServer(issuer)

        val authorizationEndpoint = serverMetadata.getString("authorization_endpoint")
        val tokenEndpoint = serverMetadata.getString("token_endpoint")
        validatePublicHttpsUrl(authorizationEndpoint, allowQuery = true)
        validatePublicHttpsUrl(tokenEndpoint, allowQuery = true)

        val scopes = if (challenge.scopes.isNotEmpty()) challenge.scopes
        else resourceMetadata.optJSONArray("scopes_supported")?.toStringList().orEmpty()

        val revocationEndpoint = serverMetadata.optString("revocation_endpoint")
            .takeIf { it.isNotBlank() }
            ?.also { validatePublicHttpsUrl(it, allowQuery = true) }
        McpOAuthDiscovery(
            resource = resource,
            resourceMetadataUrl = metadataUrl,
            issuer = issuer,
            authorizationEndpoint = authorizationEndpoint,
            tokenEndpoint = tokenEndpoint,
            revocationEndpoint = revocationEndpoint,
            scopes = scopes.distinct().filter { it.matches(SCOPE_PATTERN) },
            clientIdMetadataDocumentSupported = serverMetadata.optBoolean("client_id_metadata_document_supported", false),
            authorizationResponseIssuerSupported = serverMetadata.optBoolean("authorization_response_iss_parameter_supported", false)
        )
    }

    suspend fun verifyClientIdMetadataDocument(metadataUrl: String, redirectUri: String): String =
        withContext(Dispatchers.IO) {
            val uri = validatePublicHttpsUrl(metadataUrl, allowQuery = false)
            require(!uri.rawPath.isNullOrBlank() && uri.rawPath != "/") {
                "OAuth Client ID Metadata Documents require an HTTPS URL with a path."
            }
            val document = requestJson(uri.toString())
            val clientId = document.getString("client_id")
            require(clientId == uri.toString()) {
                "OAuth Client ID Metadata document client_id must exactly match its HTTPS document URL."
            }
            require(document.optString("client_name").isNotBlank()) {
                "OAuth Client ID Metadata document is missing client_name."
            }
            require(document.optJSONArray("redirect_uris")?.toStringList()?.contains(redirectUri) == true) {
                "OAuth Client ID Metadata document does not register the DEADSHOT AI redirect URI."
            }
            require(document.optJSONArray("grant_types")?.toStringList()?.contains("authorization_code") == true) {
                "OAuth Client ID Metadata document must allow authorization_code."
            }
            require(document.optJSONArray("response_types")?.toStringList()?.contains("code") == true) {
                "OAuth Client ID Metadata document must allow the code response type."
            }
            require(document.optString("token_endpoint_auth_method") == "none") {
                "Native public OAuth clients must use token_endpoint_auth_method=none."
            }
            clientId
        }

    private fun readUnauthorizedChallenge(resource: String): Challenge {
        val connection = McpOAuthPinnedConnectionBuilder().openConnection(Uri.parse(resource)) as HttpsURLConnection
        try {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Accept", "application/json, text/event-stream")
            connection.outputStream.use { output ->
                output.write(
                    """{"jsonrpc":"2.0","id":"oauth-discovery","method":"initialize","params":{"protocolVersion":"2025-11-25","capabilities":{},"clientInfo":{"name":"DEADSHOT AI","version":"0.1.0"}}}"""
                        .toByteArray(StandardCharsets.UTF_8)
                )
            }
            val status = connection.responseCode
            require(status == 401 || status == 403) {
                "The MCP server did not challenge unauthenticated initialization (HTTP $status)."
            }
            return parseBearerChallenge(connection.getHeaderField("WWW-Authenticate"))
        } finally {
            connection.disconnect()
        }
    }

    private fun parseBearerChallenge(header: String?): Challenge {
        if (header.isNullOrBlank()) return Challenge()
        val bearer = Regex("(?i)(?:^|,)\\s*Bearer\\b").containsMatchIn(header) ||
            header.trimStart().startsWith("Bearer", ignoreCase = true)
        if (!bearer) return Challenge()
        return Challenge(
            resourceMetadataUrl = parameter(header, "resource_metadata"),
            scopes = parameter(header, "scope")?.split(Regex("\\s+"))?.filter { it.isNotBlank() }.orEmpty()
        )
    }

    private fun parameter(header: String, name: String): String? {
        val escaped = Regex.escape(name)
        val quoted = Regex("(?i)(?:^|,)\\s*$escaped\\s*=\\s*\"((?:\\\\.|[^\"])*)\"")
            .find(header)?.groupValues?.get(1)
        if (quoted != null) return quoted.replace("\\\"", "\"").replace("\\\\", "\\")
        return Regex("(?i)(?:^|,)\\s*$escaped\\s*=\\s*([^,\\s]+)")
            .find(header)?.groupValues?.get(1)
    }

    private fun discoverAuthorizationServer(issuer: String): JSONObject {
        val uri = validatePublicHttpsUrl(issuer, allowQuery = false)
        val authority = uri.scheme + "://" + uri.rawAuthority
        val path = uri.rawPath.orEmpty().trimEnd('/')
        val oauthMetadataUrl = authority + "/.well-known/oauth-authorization-server" + path
        val oidcMetadataUrl = issuer.trimEnd('/') + "/.well-known/openid-configuration"

        val metadata = listOf(oauthMetadataUrl, oidcMetadataUrl).firstNotNullOfOrNull { candidate ->
            runCatching {
                requestJson(candidate).also { json ->
                    require(json.getString("issuer") == issuer) {
                        "Authorization server metadata issuer does not exactly match the discovered issuer."
                    }
                }
            }.getOrNull()
        } ?: throw IOException("Neither OAuth Authorization Server Metadata nor OIDC Discovery validated for the advertised issuer.")

        val methods = metadata.optJSONArray("code_challenge_methods_supported")?.toStringList().orEmpty()
        require("S256" in methods) {
            "The authorization server did not explicitly advertise PKCE S256 support; OAuth authorization is blocked."
        }
        require(metadata.optJSONArray("response_types_supported")?.toStringList()?.contains("code") == true) {
            "The authorization server does not advertise the authorization code response type."
        }
        require(metadata.optJSONArray("token_endpoint_auth_methods_supported")?.toStringList()?.contains("none") == true) {
            "The authorization server does not advertise public-client token endpoint authentication (none)."
        }
        metadata.optJSONArray("grant_types_supported")?.let { grants ->
            require("authorization_code" in grants.toStringList()) {
                "The authorization server does not advertise the authorization_code grant."
            }
        }
        return metadata
    }

    private fun requestJson(url: String): JSONObject {
        val uri = validatePublicHttpsUrl(url, allowQuery = false)
        val connection = McpOAuthPinnedConnectionBuilder().openConnection(Uri.parse(uri.toString())) as HttpsURLConnection
        try {
            connection.requestMethod = "GET"
            connection.setRequestProperty("Accept", "application/json")
            val status = connection.responseCode
            require(status in 200..299) { "OAuth metadata endpoint returned HTTP $status." }
            val body = connection.inputStream.use { readBounded(it, MAX_METADATA_BYTES) }
            return JSONObject(String(body, StandardCharsets.UTF_8))
        } finally {
            connection.disconnect()
        }
    }

    private fun resourceMetadataFallbacks(resource: URI): List<String> {
        val authority = resource.scheme + "://" + resource.rawAuthority
        val path = resource.rawPath.orEmpty().trimEnd('/')
        return listOf(
            authority + "/.well-known/oauth-protected-resource" + path,
            authority + "/.well-known/oauth-protected-resource"
        ).distinct()
    }

    private fun JSONArray.toStringList(): List<String> =
        (0 until length()).mapNotNull { index -> optString(index).takeIf { it.isNotBlank() } }

    private fun readBounded(input: java.io.InputStream, maxBytes: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            require(total <= maxBytes) { "OAuth metadata exceeds the bounded response budget." }
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private data class Challenge(val resourceMetadataUrl: String? = null, val scopes: List<String> = emptyList())

    companion object {
        private const val MAX_METADATA_BYTES = 256 * 1024
        private val SCOPE_PATTERN = Regex("[A-Za-z0-9:._/-]{1,128}")
    }
}

internal fun validatePublicHttpsUrl(raw: String, allowQuery: Boolean): URI {
    val uri = URI(raw)
    require(uri.isAbsolute && uri.scheme.equals("https", ignoreCase = true)) {
        "OAuth discovery and token endpoints must use HTTPS."
    }
    require(!uri.host.isNullOrBlank() && uri.userInfo == null && uri.fragment == null) {
        "OAuth endpoint contains an invalid host, embedded credentials or fragment."
    }
    require(allowQuery || uri.rawQuery == null) {
        "OAuth metadata URLs must not contain a query string."
    }
    require(PublicInternetHostPolicy.isPublicInternetHost(uri.host)) {
        "OAuth endpoint host must be a public-internet hostname."
    }
    return uri
}
