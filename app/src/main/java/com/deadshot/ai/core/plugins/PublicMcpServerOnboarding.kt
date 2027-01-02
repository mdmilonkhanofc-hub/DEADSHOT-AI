package com.deadshot.ai.core.plugins

import com.deadshot.ai.core.network.PublicInternetHostPolicy
import java.net.URI
import java.security.MessageDigest

/** Validated owner intent for turning an untrusted public listing into a normal MCP connection. */
data class PreparedPublicMcpConnection(
    val serverId: String,
    val endpoint: String,
    val approvedToolIds: Set<String>,
    val oauthClientId: String,
    val oauthClientMetadataUrl: String,
    val allowPersonalData: Boolean
)

object PublicMcpServerOnboarding {
    fun prepare(
        listing: PublicMcpServerListing,
        endpoint: String,
        toolIdsText: String,
        oauthClientId: String,
        oauthClientMetadataUrl: String,
        allowPersonalData: Boolean
    ): PreparedPublicMcpConnection {
        require(listing.isUntrusted && listing.status == "active" && listing.isLatest) {
            "Only active latest public registry listings can be prepared for owner review."
        }
        require(listing.name.matches(Regex("[A-Za-z0-9.-]{1,100}/[A-Za-z0-9._-]{1,96}"))) {
            "Public registry server identity is invalid."
        }
        val selectedEndpoint = endpoint.trim()
        require(selectedEndpoint in listing.remoteEndpoints) {
            "The selected MCP endpoint must exactly match one advertised by this registry listing."
        }
        val endpointUri = validatePublicEndpoint(selectedEndpoint, "MCP endpoint")
        require(endpointUri.rawQuery == null) {
            "MCP OAuth resource endpoints with query strings are not accepted."
        }
        val tools = toolIdsText.split(',', ';', '\n', '\r')
            .map(String::trim)
            .filter(String::isNotEmpty)
        require(tools.isNotEmpty() && tools.size <= MAX_TOOLS) {
            "Select between 1 and $MAX_TOOLS exact remote tool IDs."
        }
        require(tools.distinct().size == tools.size) { "The remote tool allowlist contains duplicates." }
        require(tools.all { it.matches(TOOL_ID) }) {
            "A tool ID contains unsupported characters or exceeds the supported length."
        }

        val clientId = oauthClientId.trim()
        val metadataUrl = oauthClientMetadataUrl.trim()
        require(clientId.isNotBlank() || metadataUrl.isNotBlank()) {
            "Provide a pre-registered public OAuth client ID or a Client ID Metadata URL."
        }
        require(clientId.length <= MAX_OAUTH_FIELD_CHARS && metadataUrl.length <= MAX_OAUTH_FIELD_CHARS) {
            "OAuth client information exceeds the supported size."
        }
        if (metadataUrl.isNotBlank()) {
            val metadataUri = validatePublicEndpoint(metadataUrl, "OAuth Client ID Metadata URL")
            require(metadataUri.rawQuery == null && metadataUri.rawPath.orEmpty().let { it.isNotBlank() && it != "/" }) {
                "OAuth Client ID Metadata URL must be an HTTPS document URL with a path and no query string."
            }
        }

        val identity = listing.name + "\n" + selectedEndpoint
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(identity.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(40)
        return PreparedPublicMcpConnection(
            serverId = "public-$digest",
            endpoint = selectedEndpoint,
            approvedToolIds = tools.toSet(),
            oauthClientId = clientId,
            oauthClientMetadataUrl = metadataUrl,
            allowPersonalData = allowPersonalData
        )
    }

    private fun validatePublicEndpoint(raw: String, label: String): URI {
        val uri = runCatching { URI(raw) }.getOrElse {
            throw IllegalArgumentException("$label is not a valid URI.", it)
        }
        require(uri.isAbsolute && uri.scheme.equals("https", ignoreCase = true)) {
            "$label must use HTTPS."
        }
        require(!uri.host.isNullOrBlank() && uri.userInfo == null && uri.fragment == null) {
            "$label contains an invalid host, embedded credentials or fragment."
        }
        require(PublicInternetHostPolicy.isAllowedHttpsUrl(uri.toString())) {
            "$label host is not permitted by the public HTTPS host policy."
        }
        return uri
    }

    private val TOOL_ID = Regex("[A-Za-z0-9_.:-]{1,160}")

    private const val MAX_TOOLS = 128
    private const val MAX_OAUTH_FIELD_CHARS = 2_048
}
