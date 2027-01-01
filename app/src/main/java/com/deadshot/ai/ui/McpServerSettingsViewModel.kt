package com.deadshot.ai.ui

import android.content.Context
import android.content.Intent
import com.deadshot.ai.core.mcp.McpOAuthAuthorizationActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.deadshot.ai.core.mcp.McpAvailableTool
import com.deadshot.ai.core.mcp.McpServerConfiguration
import com.deadshot.ai.core.mcp.McpServerManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class McpServerSettingsState(
    val serverId: String = "",
    val endpoint: String = "",
    val bearerToken: String = "",
    val oauthClientId: String = "",
    val oauthClientMetadataUrl: String = "",
    val approvedToolIds: String = "",
    val readOnlyToolIds: String = "",
    val lowRiskToolIds: String = "",
    /** Explicit owner consent; disabled by default for least-privilege MCP sharing. */
    val allowPersonalData: Boolean = false,
    val servers: List<McpServerConfiguration> = emptyList(),
    val connectedTools: List<McpAvailableTool> = emptyList(),
    val auditEvents: List<com.deadshot.ai.core.mcp.McpAuditEvent> = emptyList(),
    val busy: Boolean = false,
    val message: String? = null
)

private suspend fun <T> runMcpOperation(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (failure: Exception) {
    Result.failure(failure)
}

/** Owner-controlled MCP setup. The bearer token is never loaded back from the vault. */
class McpServerSettingsViewModel(
    private val manager: McpServerManager
) : ViewModel() {
    private val mutableState = MutableStateFlow(
        McpServerSettingsState(servers = manager.configurations())
    )
    val state = mutableState.asStateFlow()

    fun setServerId(value: String) { mutableState.value = mutableState.value.copy(serverId = value.take(80)) }
    fun setEndpoint(value: String) { mutableState.value = mutableState.value.copy(endpoint = value.take(2_000)) }
    fun setBearerToken(value: String) { mutableState.value = mutableState.value.copy(bearerToken = value) }
    fun setOAuthClientId(value: String) { mutableState.value = mutableState.value.copy(oauthClientId = value.take(2_048)) }
    fun setOAuthClientMetadataUrl(value: String) { mutableState.value = mutableState.value.copy(oauthClientMetadataUrl = value.take(2_048)) }
    fun setApprovedToolIds(value: String) { mutableState.value = mutableState.value.copy(approvedToolIds = value) }
    fun setReadOnlyToolIds(value: String) { mutableState.value = mutableState.value.copy(readOnlyToolIds = value) }
    fun setLowRiskToolIds(value: String) { mutableState.value = mutableState.value.copy(lowRiskToolIds = value) }
    fun setAllowPersonalData(value: Boolean) {
        mutableState.value = mutableState.value.copy(allowPersonalData = value)
    }

    fun refresh() {
        val current = mutableState.value
        mutableState.value = current.copy(
            servers = manager.configurations(),
            connectedTools = manager.availableTools()
        )
        viewModelScope.launch {
            val events = runCatching { manager.recentAuditEvents() }.getOrDefault(emptyList())
            mutableState.value = mutableState.value.copy(auditEvents = events)
        }
    }

    fun saveAndConnect() {
        val snapshot = mutableState.value
        if (snapshot.busy) return
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(busy = true, message = null)
            try {
                val approved = parseIds(snapshot.approvedToolIds)
                val readOnly = parseIds(snapshot.readOnlyToolIds)
                val lowRisk = parseIds(snapshot.lowRiskToolIds)
                require(approved.isNotEmpty()) { "At least one exact remote tool ID must be allowlisted." }
                require(readOnly.all { it in approved } && lowRisk.all { it in approved }) {
                    "Read-only and low-risk IDs must be members of the approved tool allowlist."
                }
                require(readOnly.intersect(lowRisk).isEmpty()) {
                    "A tool cannot be classified as both read-only and low-risk write."
                }
                manager.approveAndSave(
                    serverId = snapshot.serverId.trim(),
                    endpoint = snapshot.endpoint.trim(),
                    bearerToken = snapshot.bearerToken,
                    approvedToolIds = approved,
                    readOnlyToolIds = readOnly,
                    lowRiskToolIds = lowRisk,
                    allowPersonalData = snapshot.allowPersonalData
                )
                val tools = manager.connect(snapshot.serverId.trim())
                mutableState.value = mutableState.value.copy(
                    bearerToken = "",
                    servers = manager.configurations(),
                    connectedTools = manager.availableTools(),
                    auditEvents = manager.recentAuditEvents(),
                    busy = false,
                    message = "MCP connection established. ${tools.size} owner-allowlisted tools discovered. Every unclassified tool remains high-risk."
                )
            } catch (cancelled: CancellationException) {
                mutableState.value = mutableState.value.copy(
                    busy = false,
                    bearerToken = "",
                    message = "MCP setup cancelled. Review the saved server state before reconnecting."
                )
                throw cancelled
            } catch (error: Exception) {
                mutableState.value = mutableState.value.copy(
                    servers = manager.configurations(),
                    connectedTools = manager.availableTools(),
                    auditEvents = manager.recentAuditEvents(),
                    busy = false,
                    bearerToken = "",
                    message = "MCP setup did not complete: ${error.message ?: error.javaClass.simpleName}"
                )
            }
        }
    }

    /**
     * Persist the owner allowlist first, then start system-browser OAuth. The authorization
     * activity performs RFC 9728 discovery, PKCE S256 and encrypted AuthState persistence.
     */
    fun authorizeWithOAuth(context: Context) {
        val snapshot = mutableState.value
        if (snapshot.busy) return
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(busy = true, message = null)
            try {
                val approved = parseIds(snapshot.approvedToolIds)
                val readOnly = parseIds(snapshot.readOnlyToolIds)
                val lowRisk = parseIds(snapshot.lowRiskToolIds)
                require(snapshot.serverId.isNotBlank() && snapshot.endpoint.isNotBlank()) {
                    "MCP server ID and HTTPS endpoint are required."
                }
                require(approved.isNotEmpty()) {
                    "At least one exact remote tool ID must be allowlisted before OAuth."
                }
                require(readOnly.all { it in approved } && lowRisk.all { it in approved }) {
                    "Read-only and low-risk IDs must be members of the approved tool allowlist."
                }
                require(readOnly.intersect(lowRisk).isEmpty()) {
                    "A tool cannot be classified as both read-only and low-risk write."
                }
                require(snapshot.oauthClientId.isNotBlank() || snapshot.oauthClientMetadataUrl.isNotBlank()) {
                    "Enter a pre-registered OAuth client ID or a hosted Client ID Metadata Document URL."
                }
                manager.approveAndSave(
                    serverId = snapshot.serverId.trim(),
                    endpoint = snapshot.endpoint.trim(),
                    bearerToken = "",
                    approvedToolIds = approved,
                    readOnlyToolIds = readOnly,
                    lowRiskToolIds = lowRisk,
                    allowPersonalData = snapshot.allowPersonalData
                )
                val intent = Intent(context, McpOAuthAuthorizationActivity::class.java)
                    .putExtra(McpOAuthAuthorizationActivity.EXTRA_SERVER_ID, snapshot.serverId.trim())
                    .putExtra(McpOAuthAuthorizationActivity.EXTRA_ENDPOINT, snapshot.endpoint.trim())
                    .putExtra(McpOAuthAuthorizationActivity.EXTRA_CLIENT_ID, snapshot.oauthClientId.trim())
                    .putExtra(
                        McpOAuthAuthorizationActivity.EXTRA_CLIENT_METADATA_URL,
                        snapshot.oauthClientMetadataUrl.trim()
                    )
                context.startActivity(intent)
                mutableState.value = mutableState.value.copy(
                    bearerToken = "",
                    servers = manager.configurations(),
                    busy = false,
                    message = "Owner allowlist saved. Complete OAuth in the system browser to connect."
                )
            } catch (cancelled: CancellationException) {
                mutableState.value = mutableState.value.copy(
                    busy = false,
                    bearerToken = "",
                    message = "MCP OAuth setup cancelled."
                )
                throw cancelled
            } catch (failure: Exception) {
                mutableState.value = mutableState.value.copy(
                    servers = manager.configurations(),
                    busy = false,
                    bearerToken = "",
                    message = "MCP OAuth setup could not start: ${failure.message ?: failure.javaClass.simpleName}"
                )
            }
        }
    }

    fun connect(serverId: String) {
        if (mutableState.value.busy) return
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(busy = true, message = null)
            try {
                runMcpOperation { manager.connect(serverId) }
                    .onSuccess { tools ->
                        mutableState.value = mutableState.value.copy(
                            servers = manager.configurations(),
                            connectedTools = manager.availableTools(),
                            auditEvents = manager.recentAuditEvents(),
                            message = "Connected to $serverId. ${tools.size} approved tools are available."
                        )
                    }
                    .onFailure {
                        mutableState.value = mutableState.value.copy(
                            message = "Connection failed closed: ${it.message ?: it.javaClass.simpleName}"
                        )
                    }
            } catch (cancelled: CancellationException) {
                mutableState.value = mutableState.value.copy(message = "MCP connection cancelled.")
                throw cancelled
            } finally {
                mutableState.value = mutableState.value.copy(busy = false)
            }
        }
    }

    fun disable(serverId: String) {
        if (mutableState.value.busy) return
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(busy = true)
            try {
                runMcpOperation { manager.disable(serverId) }
                    .onSuccess {
                        mutableState.value = mutableState.value.copy(
                            servers = manager.configurations(),
                            connectedTools = manager.availableTools(),
                            auditEvents = manager.recentAuditEvents(),
                            message = "$serverId disabled and disconnected."
                        )
                    }
                    .onFailure {
                        mutableState.value = mutableState.value.copy(message = it.message)
                    }
            } catch (cancelled: CancellationException) {
                mutableState.value = mutableState.value.copy(message = "MCP disable cancelled.")
                throw cancelled
            } finally {
                mutableState.value = mutableState.value.copy(busy = false)
            }
        }
    }

    fun remove(serverId: String) {
        if (mutableState.value.busy) return
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(busy = true)
            try {
                runMcpOperation { manager.remove(serverId) }
                    .onSuccess {
                        mutableState.value = mutableState.value.copy(
                            servers = manager.configurations(),
                            connectedTools = manager.availableTools(),
                            auditEvents = manager.recentAuditEvents(),
                            message = "$serverId removed; its vault credential was deleted."
                        )
                    }
                    .onFailure {
                        mutableState.value = mutableState.value.copy(message = it.message)
                    }
            } catch (cancelled: CancellationException) {
                mutableState.value = mutableState.value.copy(message = "MCP removal cancelled.")
                throw cancelled
            } finally {
                mutableState.value = mutableState.value.copy(busy = false)
            }
        }
    }

    private fun parseIds(value: String): Set<String> =
        value.split(',', ';', '\n', '\t')
            .map(String::trim)
            .filter(String::isNotBlank)
            .toSet()
}
