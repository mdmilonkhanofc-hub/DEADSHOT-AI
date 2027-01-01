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
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal const val MCP_OAUTH_STATE_PREFIX = "mcp-oauth-v1:"

/**
 * Reads static bearer credentials or an encrypted AppAuth AuthState from the Android Keystore vault.
 * AppAuth automatically refreshes expired tokens and the updated refresh-token state is persisted
 * back to the same encrypted vault entry. Refreshes are serialized per MCP server.
 */
class McpOAuthTokenProvider(
    context: Context,
    private val vault: ApiKeyVault
) : McpSecretProvider {
    private val appContext = context.applicationContext
    private val locks = ConcurrentHashMap<String, Mutex>()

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
