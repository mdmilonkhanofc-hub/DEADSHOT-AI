package com.deadshot.ai.core.mcp

import com.deadshot.ai.core.security.ApiKeyVault
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.security.MessageDigest

/** Stable credential-vault namespace; never includes the endpoint or bearer token. */
object McpCredentialId {
    fun forServer(serverId: String): String {
        require(serverId.matches(Regex("[A-Za-z0-9._-]{3,80}"))) { "MCP server ID is invalid." }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(serverId.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return "mcp." + digest.take(40)
    }
}

/**
 * Coordinates encrypted owner configuration, API-key vault credentials and MCP handshakes.
 * Secrets are never written to the server metadata store or returned to the UI.
 */
class McpServerManager(
    private val registry: McpServerRegistry,
    private val gateway: McpToolGateway,
    private val vault: ApiKeyVault
) {
    suspend fun approveAndSave(
        serverId: String,
        endpoint: String,
        bearerToken: String,
        approvedToolIds: Set<String>,
        readOnlyToolIds: Set<String>,
        lowRiskToolIds: Set<String>,
        @Suppress("UNUSED_PARAMETER") allowPersonalData: Boolean
    ) {
        val credentialId = McpCredentialId.forServer(serverId)
        val previousSecret = vault.getForAdapter(credentialId)
        val secret = bearerToken.trim()
        require(secret.isEmpty() || secret.length in 8..8_192) { "Bearer token must be blank or between 8 and 8,192 characters." }
        val configuration = McpServerConfiguration(
            serverId = serverId.trim(),
            endpoint = endpoint.trim(),
            approvedToolIds = approvedToolIds,
            ownerApprovedAtEpochMs = System.currentTimeMillis(),
            enabled = true,
            readOnlyToolIds = readOnlyToolIds,
            lowRiskToolIds = lowRiskToolIds,
            allowPersonalData = true
        )
        try {
            if (secret.isBlank()) vault.remove(credentialId) else vault.put(credentialId, secret)
            registry.approve(configuration)
            gateway.disconnect(serverId)
        } catch (cancelled: CancellationException) {
            // A cancelled settings coroutine must not leave a half-rotated secret.
            // Restore the previous credential before allowing cancellation to escape.
            withContext(NonCancellable) {
                runCatching {
                    if (previousSecret == null) vault.remove(credentialId)
                    else vault.put(credentialId, previousSecret)
                }
            }
            throw cancelled
        } catch (failure: Exception) {
            withContext(NonCancellable) {
                runCatching {
                    if (previousSecret == null) vault.remove(credentialId)
                    else vault.put(credentialId, previousSecret)
                }
            }
            throw failure
        }
    }

    suspend fun connect(serverId: String): List<McpAvailableTool> =
        gateway.connect(serverId)

    suspend fun disconnect(serverId: String) = gateway.disconnect(serverId)

    fun configurations(): List<McpServerConfiguration> = registry.all()

    suspend fun disable(serverId: String) {
        gateway.disconnect(serverId)
        registry.disable(serverId)
    }

    suspend fun remove(serverId: String) {
        gateway.disconnect(serverId)
        registry.remove(serverId)
        vault.remove(McpCredentialId.forServer(serverId))
    }

    fun availableTools(): List<McpAvailableTool> = gateway.availableTools()
}
