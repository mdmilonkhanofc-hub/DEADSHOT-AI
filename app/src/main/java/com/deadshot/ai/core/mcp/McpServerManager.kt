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
    private val vault: ApiKeyVault,
    private val auditStore: EncryptedMcpAuditStore? = null,
    private val credentialRevoker: McpCredentialRevoker? = null
) {
    suspend fun approveAndSave(
        serverId: String,
        endpoint: String,
        bearerToken: String,
        approvedToolIds: Set<String>,
        readOnlyToolIds: Set<String>,
        lowRiskToolIds: Set<String>,
        allowPersonalData: Boolean
    ) {
        val normalizedServerId = serverId.trim()
        val credentialId = McpCredentialId.forServer(normalizedServerId)
        val previousSecret = vault.getForAdapter(credentialId)
        val previousConfiguration = registry.get(normalizedServerId)
        val secret = bearerToken.trim()
        require(secret.isEmpty() || secret.length >= 8) { "Bearer token must be blank or contain at least 8 characters." }
        val configuration = McpServerConfiguration(
            serverId = normalizedServerId,
            endpoint = endpoint.trim(),
            approvedToolIds = approvedToolIds,
            ownerApprovedAtEpochMs = System.currentTimeMillis(),
            enabled = true,
            readOnlyToolIds = readOnlyToolIds,
            lowRiskToolIds = lowRiskToolIds,
            allowPersonalData = allowPersonalData
        )
        try {
            if (secret.isBlank()) vault.remove(credentialId) else vault.put(credentialId, secret)
            registry.approve(configuration)
            gateway.disconnect(normalizedServerId)
        } catch (cancelled: CancellationException) {
            // A cancelled settings coroutine must not leave a half-rotated secret.
            // Restore the previous credential before allowing cancellation to escape.
            rollbackApprovalState(
                normalizedServerId, credentialId, previousSecret, previousConfiguration, cancelled
            )
            throw cancelled
        } catch (failure: Exception) {
            rollbackApprovalState(
                normalizedServerId, credentialId, previousSecret, previousConfiguration, failure
            )
            throw failure
        }
    }

    suspend fun connect(serverId: String): List<McpAvailableTool> =
        gateway.connect(serverId)

    /** Discover remote tools after OAuth without asking the owner to type IDs or endpoints. */
    suspend fun discoverTools(serverId: String): List<McpAvailableTool> =
        gateway.discoverTools(serverId)

    /**
     * Persist the exact tool IDs returned by the authenticated handshake while
     * preserving the encrypted OAuth credential and the owner's data-sharing choice.
     * Unknown remote tools remain HIGH_RISK and require per-action approval.
     */
    suspend fun approveDiscoveredTools(serverId: String, tools: List<McpAvailableTool>) {
        val existing = requireNotNull(registry.get(serverId)) {
            "The staged app connection is no longer available."
        }
        require(existing.enabled) { "The staged app connection is disabled." }
        require(tools.isNotEmpty() && tools.size <= MAX_DISCOVERED_TOOLS) {
            "The app returned no tools or exceeded the supported tool limit."
        }
        require(tools.all { it.serverId == serverId }) {
            "The app returned a tool for a different server identity."
        }
        val names = tools.map { it.name }
        require(names.distinct().size == names.size &&
            names.all { it.matches(Regex("[A-Za-z0-9_.:-]{1,128}")) }
        ) { "The app returned duplicate or invalid tool identifiers." }
        registry.approve(
            existing.copy(
                approvedToolIds = names.toSet(),
                readOnlyToolIds = emptySet(),
                lowRiskToolIds = emptySet(),
                ownerApprovedAtEpochMs = System.currentTimeMillis()
            )
        )
    }


    suspend fun disconnect(serverId: String) = gateway.disconnect(serverId)

    fun configurations(): List<McpServerConfiguration> = registry.all()

    /**
     * Re-enables an existing owner-approved connector without changing its endpoint,
     * credential, tool allowlist or risk classifications. Failed handshakes roll back
     * the enabled bit so a broken connection cannot remain silently executable.
     */
    suspend fun enable(serverId: String): List<McpAvailableTool> {
        val existing = requireNotNull(registry.get(serverId)) {
            "MCP server is not configured in the owner's registry."
        }
        val changedState = !existing.enabled
        if (changedState) {
            registry.approve(
                existing.copy(
                    enabled = true,
                    ownerApprovedAtEpochMs = System.currentTimeMillis()
                )
            )
        }
        return try {
            gateway.connect(serverId)
        } catch (cancelled: CancellationException) {
            if (changedState) {
                withContext(NonCancellable) {
                    runCatching { gateway.disconnect(serverId) }
                        .onFailure(cancelled::addSuppressed)
                    runCatching { registry.disable(serverId) }
                        .onFailure(cancelled::addSuppressed)
                }
            }
            throw cancelled
        } catch (failure: Exception) {
            if (changedState) {
                withContext(NonCancellable) {
                    runCatching { gateway.disconnect(serverId) }
                        .onFailure(failure::addSuppressed)
                    runCatching { registry.disable(serverId) }
                        .onFailure(failure::addSuppressed)
                }
            }
            throw failure
        }
    }

    suspend fun disable(serverId: String) {
        gateway.disconnect(serverId)
        registry.disable(serverId)
    }

    suspend fun remove(serverId: String) {
        val normalizedServerId = serverId.trim()
        val credentialId = McpCredentialId.forServer(normalizedServerId)
        val previousConfiguration = registry.get(normalizedServerId)
        val previousSecret = vault.getForAdapter(credentialId)
        var remoteRevocationConfirmed = false
        try {
            gateway.disconnect(normalizedServerId)
            if (!previousSecret.isNullOrBlank()) {
                remoteRevocationConfirmed = credentialRevoker?.revoke(normalizedServerId) == true
                auditStore?.record(
                    McpAuditEvent(
                        serverId = normalizedServerId,
                        toolName = null,
                        outcome = if (remoteRevocationConfirmed) {
                            McpAuditOutcome.TOKEN_REVOKED
                        } else {
                            McpAuditOutcome.TOKEN_REVOCATION_UNAVAILABLE
                        }
                    )
                )
            }
            registry.remove(normalizedServerId)
            vault.remove(credentialId)
        } catch (cancelled: CancellationException) {
            if (remoteRevocationConfirmed) {
                // A revoked remote refresh token must never be restored into the local vault.
                withContext(NonCancellable) {
                    runCatching { gateway.disconnect(normalizedServerId) }
                        .onFailure(cancelled::addSuppressed)
                    runCatching { registry.remove(normalizedServerId) }
                        .onFailure(cancelled::addSuppressed)
                    runCatching { vault.remove(credentialId) }
                        .onFailure(cancelled::addSuppressed)
                }
            } else {
                rollbackApprovalState(
                    normalizedServerId, credentialId, previousSecret, previousConfiguration, cancelled
                )
            }
            throw cancelled
        } catch (failure: Exception) {
            if (remoteRevocationConfirmed) {
                // Revocation is irreversible. Complete local removal instead of rolling back
                // to a refresh token the authorization server has already invalidated.
                withContext(NonCancellable) {
                    runCatching { gateway.disconnect(normalizedServerId) }
                        .onFailure(failure::addSuppressed)
                    runCatching { registry.remove(normalizedServerId) }
                        .onFailure(failure::addSuppressed)
                    runCatching { vault.remove(credentialId) }
                        .onFailure(failure::addSuppressed)
                }
            } else {
                rollbackApprovalState(
                    normalizedServerId, credentialId, previousSecret, previousConfiguration, failure
                )
            }
            throw failure
        }
    }

    /**
     * A credential and its encrypted owner allowlist are one logical approval record.
     * Roll back both sides on failure/cancellation and attach any rollback failure so
     * the caller cannot mistake an inconsistent security state for a normal operation error.
     */
    private companion object { const val MAX_DISCOVERED_TOOLS = 128 }

    private suspend fun rollbackApprovalState(
        serverId: String,
        credentialId: String,
        previousSecret: String?,
        previousConfiguration: McpServerConfiguration?,
        originalFailure: Exception
    ) = withContext(NonCancellable) {
        // Detach the remote runtime first. Even if persistent rollback fails, no
        // connected client may continue using a partially rotated credential/config.
        runCatching { gateway.disconnect(serverId) }
            .onFailure(originalFailure::addSuppressed)

        val configurationRestored = runCatching {
            registry.restoreFromSnapshot(serverId, previousConfiguration)
        }
        configurationRestored.onFailure(originalFailure::addSuppressed)

        if (configurationRestored.isFailure) {
            // A server config that could not be restored must not stay enabled with
            // an uncertain token. Disable it and remove the credential best-effort.
            runCatching { registry.disable(serverId) }
                .onFailure(originalFailure::addSuppressed)
            runCatching { vault.remove(credentialId) }
                .onFailure(originalFailure::addSuppressed)
            return@withContext
        }

        val credentialRestored = runCatching {
            if (previousSecret == null) vault.remove(credentialId)
            else vault.put(credentialId, previousSecret)
        }
        credentialRestored.onFailure(originalFailure::addSuppressed)

        if (credentialRestored.isFailure) {
            // Fail closed if the encrypted vault could not restore the matching secret.
            runCatching { registry.disable(serverId) }
                .onFailure(originalFailure::addSuppressed)
            runCatching { vault.remove(credentialId) }
                .onFailure(originalFailure::addSuppressed)
        }
    }

    /** Calls a discovered tool through the same host allowlist, schema, risk and audit gateway. */
    suspend fun callTool(
        serverId: String,
        toolName: String,
        arguments: org.json.JSONObject,
        ownerApproved: Boolean,
        sensitivity: com.deadshot.ai.core.brain.DataSensitivity
    ): McpToolResult = gateway.callTool(
        serverId = serverId,
        toolName = toolName,
        arguments = arguments,
        ownerApproved = ownerApproved,
        sensitivity = sensitivity
    )

    fun requiresOwnerApproval(serverId: String, toolName: String): Boolean =
        gateway.requiresOwnerApproval(serverId, toolName)

    fun availableTools(): List<McpAvailableTool> = gateway.availableTools()

    suspend fun recentAuditEvents(limit: Int = 50): List<McpAuditEvent> =
        auditStore?.recent(limit).orEmpty()
}
