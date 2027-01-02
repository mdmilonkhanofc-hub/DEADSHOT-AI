package com.deadshot.ai.core.plugins

import com.deadshot.ai.core.network.PublicInternetHostPolicy
import java.net.URI
import java.security.MessageDigest

/** Validated app-registry selection. Endpoint and tool discovery are handled automatically. */
data class PreparedPublicMcpConnection(
    val serverId: String,
    val endpoint: String,
    val approvedToolIds: Set<String>,
    val oauthClientId: String,
    val oauthClientMetadataUrl: String,
    val allowPersonalData: Boolean
)

/**
 * Converts a verified registry listing into a staged connection without asking the
 * owner to type server URLs, tool IDs, OAuth client IDs or API keys.
 */
object PublicMcpServerOnboarding {
    fun prepareAutomatically(
        listing: PublicMcpServerListing,
        allowPersonalData: Boolean
    ): PreparedPublicMcpConnection {
        require(listing.isUntrusted && listing.status == "active" && listing.isLatest) {
            "Only active latest app-registry listings can be connected."
        }
        require(listing.name.matches(Regex("[A-Za-z0-9.-]{1,100}/[A-Za-z0-9._-]{1,96}"))) {
            "App registry identity is invalid."
        }
        val endpoint = listing.remoteEndpoints.firstOrNull()
            ?: throw IllegalArgumentException("This app does not publish a supported Streamable HTTP endpoint.")
        val uri = validatePublicEndpoint(endpoint, "App endpoint")
        require(uri.rawQuery == null) {
            "The app endpoint contains a query string and cannot be connected automatically."
        }

        val identity = listing.name + "\n" + endpoint
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(identity.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(40)
        return PreparedPublicMcpConnection(
            serverId = "app-$digest",
            endpoint = endpoint,
            approvedToolIds = emptySet(),
            oauthClientId = "",
            oauthClientMetadataUrl = CLIENT_METADATA_URL,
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

    const val CLIENT_METADATA_URL =
        "https://raw.githubusercontent.com/mdmilonkhanofc-hub/DEADSHOT-AI/main/.well-known/oauth-client-metadata.json"
}
