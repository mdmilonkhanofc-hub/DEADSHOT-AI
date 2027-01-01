package com.deadshot.ai.core.mcp

import android.content.Context
import com.deadshot.ai.core.security.ApiKeyVault
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.suspendCancellableCoroutine
import net.openid.appauth.AppAuthConfiguration
import net.openid.appauth.AuthState
import net.openid.appauth.AuthorizationService
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal const val MCP_OAUTH_STATE_PREFIX = "mcp-oauth-v1:"

fun interface McpCredentialRevoker {
    /** Returns true only when the remote authorization server confirmed revocation. */
    suspend fun revoke(serverId: String): Boolean
}

/**
 * Reads static bearer credentials or an encrypted AppAuth AuthState from the Android Keystore vault.
 * AppAuth automatically refreshes expired tokens and the updated refresh-token state is persisted
 * back to the same encrypted vault entry. Refreshes are serialized per MCP server.
 */
class McpOAuthTokenProvider(
    context: Context,
    private val vault: ApiKeyVault,
    private val registry: McpServerRegistry
) : McpSecretProvider, McpCredentialRevoker {
    private val appContext = context.applicationContext
    private val locks = ConcurrentHashMap<String, Mutex>()

    /**
     * Revokes the refresh token where the authorization server advertises RFC 7009 support.
     * Static bearer secrets and providers without a revocation endpoint return false so the
     * caller can record that only local credential removal was possible.
     */
    override suspend fun revoke(serverId: String): Boolean {
        val credentialId = McpCredentialId.forServer(serverId)
        return locks.getOrPut(credentialId) { Mutex() }.withLock {
            val credential = vault.getForAdapter(credentialId) ?: return@withLock true
            if (!credential.startsWith(MCP_OAUTH_STATE_PREFIX)) return@withLock false

            val authState = try {
                AuthState.jsonDeserialize(credential.removePrefix(MCP_OAUTH_STATE_PREFIX))
            } catch (_: Exception) {
                throw SecurityException("The encrypted MCP OAuth authorization state is invalid.")
            }
            val token = authState.refreshToken ?: authState.accessToken
            if (token.isNullOrBlank()) return@withLock true

            val configuration = requireNotNull(registry.get(serverId)) {
                "The owner-approved MCP resource is no longer configured."
            }
            val discovery = McpOAuthDiscoveryClient().discover(configuration.endpoint)
            val endpoint = discovery.revocationEndpoint ?: return@withLock false
            val clientId = authState.lastAuthorizationResponse?.request?.clientId
                ?: throw SecurityException("The MCP OAuth client ID is missing from encrypted authorization state.")

            revokeRemoteToken(
                endpoint = endpoint,
                token = token,
                tokenTypeHint = if (!authState.refreshToken.isNullOrBlank()) "refresh_token" else "access_token",
                clientId = clientId
            )
            true
        }
    }

    private fun revokeRemoteToken(
        endpoint: String,
        token: String,
        tokenTypeHint: String,
        clientId: String
    ) {
        val connection = McpOAuthPinnedConnectionBuilder()
            .openConnection(android.net.Uri.parse(endpoint)) as javax.net.ssl.HttpsURLConnection
        try {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            connection.setRequestProperty("Accept", "application/json")
            val fields = linkedMapOf(
                "token" to token,
                "token_type_hint" to tokenTypeHint,
                "client_id" to clientId
            )
            val body = fields.entries.joinToString("&") { (key, value) ->
                URLEncoder.encode(key, StandardCharsets.UTF_8.name()) + "=" +
                    URLEncoder.encode(value, StandardCharsets.UTF_8.name())
            }
            connection.outputStream.use { output ->
                output.write(body.toByteArray(StandardCharsets.UTF_8))
            }
            val status = connection.responseCode
            require(status in 200..299) {
                "The authorization server did not confirm token revocation (HTTP $status)."
            }
            // RFC 7009 defines HTTP 200 for both a revoked and already-invalid token.
        } finally {
            connection.disconnect()
        }
    }

    override suspend fun bearerToken(serverId: String): String? {
        val credentialId = McpCredentialId.forServer(serverId)
        return locks.getOrPut(credentialId) { Mutex() }.withLock {
            val credential = vault.getForAdapter(credentialId) ?: return@withLock null
            if (!credential.startsWith(MCP_OAUTH_STATE_PREFIX)) {
                return@withLock credential
            }

            val stateJson = credential.removePrefix(MCP_OAUTH_STATE_PREFIX)
            val authState = try {
                AuthState.jsonDeserialize(stateJson)
            } catch (_: Exception) {
                throw SecurityException("The encrypted MCP OAuth authorization state is invalid.")
            }
            val authService = AuthorizationService(
                appContext,
                AppAuthConfiguration.Builder()
                    .setConnectionBuilder(McpOAuthPinnedConnectionBuilder())
                    .build()
            )
            try {
                val resource = requireNotNull(registry.get(serverId)) {
                    "The owner-approved MCP resource is no longer configured."
                }.endpoint
                val accessToken = suspendCancellableCoroutine<String> { continuation ->
                    // RFC 8707 requires the same resource indicator during refresh requests.
                    authState.performActionWithFreshTokens(authService, mapOf("resource" to resource)) { token, _, exception ->
                        if (!continuation.isActive) return@performActionWithFreshTokens
                        when {
                            exception != null -> continuation.resumeWithException(
                                IOException("MCP OAuth could not obtain a fresh access token.")
                            )
                            token.isNullOrBlank() -> continuation.resumeWithException(
                                IOException("MCP OAuth authorization has no usable access token.")
                            )
                            else -> continuation.resume(token)
                        }
                    }
                }
                // AuthState is updated by performActionWithFreshTokens, including refresh-token rotation.
                vault.put(credentialId, MCP_OAUTH_STATE_PREFIX + authState.jsonSerializeString())
                accessToken
            } finally {
                authService.dispose()
            }
        }
    }
}
