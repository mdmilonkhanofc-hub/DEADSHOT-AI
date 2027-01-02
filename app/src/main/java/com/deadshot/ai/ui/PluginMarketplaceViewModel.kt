package com.deadshot.ai.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.deadshot.ai.core.plugins.PluginMarketplaceItem
import com.deadshot.ai.core.plugins.PluginMarketplaceManager
import com.deadshot.ai.core.plugins.OfficialMcpRegistryClient
import com.deadshot.ai.core.plugins.PublicMcpServerListing
import com.deadshot.ai.core.plugins.PublicMcpServerOnboarding
import com.deadshot.ai.core.plugins.NativeOpenApiPluginCatalogSource
import com.deadshot.ai.core.mcp.McpServerManager
import com.deadshot.ai.core.mcp.McpOAuthAuthorizationActivity
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class PluginMarketplaceUiState(
    val query: String = "",
    val items: List<PluginMarketplaceItem> = emptyList(),
    val busy: Boolean = false,
    val message: String? = null,
    val publicListings: List<PublicMcpServerListing> = emptyList(),
    val publicRegistryMessage: String? = null
)

/** Owner-facing lifecycle controller; all runtime work is delegated to the host plugin manager. */
class PluginMarketplaceViewModel(
    private val manager: PluginMarketplaceManager,
    private val publicRegistry: OfficialMcpRegistryClient = OfficialMcpRegistryClient(),
    private val mcpServerManager: McpServerManager? = null,
    private val nativeOpenApiCatalog: NativeOpenApiPluginCatalogSource? = null,
    context: Context? = null
) : ViewModel() {
    private val applicationContext = context?.applicationContext
    private var publicSearchJob: Job? = null
    private var publicSearchGeneration = 0L
    private var localSearchJob: Job? = null
    private var localSearchGeneration = 0L
    private val mutableState = MutableStateFlow(PluginMarketplaceUiState())
    val state = mutableState.asStateFlow()

    init {
        refresh()
    }

    fun setQuery(value: String) {
        val next = value.take(120)
        val localGeneration = ++localSearchGeneration
        mutableState.value = mutableState.value.copy(
            query = next,
            publicListings = filterPublicListings(mutableState.value.publicListings, next)
        )
        localSearchJob?.cancel()
        localSearchJob = viewModelScope.launch {
            val search = withContext(Dispatchers.IO) { runCatching { manager.search(next) } }
            if (localGeneration == localSearchGeneration) {
                mutableState.value = mutableState.value.copy(
                    items = search.getOrDefault(emptyList()),
                    message = search.exceptionOrNull()?.let {
                        "Plugin registry unavailable: " + (it.message ?: it.javaClass.simpleName).take(220)
                    } ?: mutableState.value.message
                )
            }
        }
        publicSearchJob?.cancel()
        val publicGeneration = ++publicSearchGeneration
        if (next.isBlank() || next.trim().length >= 3) {
            publicSearchJob = viewModelScope.launch {
                try {
                    val found = withContext(Dispatchers.IO) { publicRegistry.discover(next) }
                    if (publicGeneration == publicSearchGeneration) {
                        mutableState.value = mutableState.value.copy(
                            publicListings = found,
                            publicRegistryMessage = "Official MCP Registry: read-only discovery. Listings are untrusted and are not installed or connected automatically."
                        )
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    if (publicGeneration == publicSearchGeneration) {
                        mutableState.value = mutableState.value.copy(
                            publicRegistryMessage = "Public MCP Registry unavailable: " +
                                (failure.message ?: failure.javaClass.simpleName).take(180)
                        )
                    }
                }
            }
        } else {
            mutableState.value = mutableState.value.copy(
                publicListings = emptyList(),
                publicRegistryMessage = "Type at least three characters to search the public MCP Registry."
            )
        }
    }

    private fun filterPublicListings(
        listings: List<PublicMcpServerListing>,
        query: String
    ): List<PublicMcpServerListing> {
        val normalized = query.trim().lowercase()
        if (normalized.isBlank()) return listings
        return listings.filter { listing ->
            listOf(listing.name, listing.title, listing.description, listing.publisherNamespace)
                .any { normalized in it.lowercase() } ||
                listing.remoteEndpoints.any { normalized in it.lowercase() }
        }
    }

    fun refresh() {
        if (mutableState.value.busy) return
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(busy = true, message = null)
            try {
                val query = mutableState.value.query
                val searchGeneration = localSearchGeneration
                val (items, filteredItems, publicResults) = withContext(Dispatchers.IO) {
                    val catalogItems = manager.refreshCatalog()
                    val searchItems = manager.search(query)
                    val listings = runCatching { publicRegistry.discover(query) }
                    Triple(catalogItems, searchItems, listings)
                }
                val latestQueryUnchanged = searchGeneration == localSearchGeneration
                mutableState.value = mutableState.value.copy(
                    items = if (latestQueryUnchanged) filteredItems else mutableState.value.items,
                    publicListings = if (latestQueryUnchanged) publicResults.getOrDefault(emptyList()) else mutableState.value.publicListings,
                    busy = false,
                    message = if (items.isEmpty()) {
                        "No configured/native plugin providers were returned. Public discovery results are listed separately below."
                    } else {
                        "Configured MCP/native provider catalog refreshed."
                    },
                    publicRegistryMessage = if (latestQueryUnchanged) publicResults.fold(
                        onSuccess = { "Official MCP Registry returned " + it.size + " active latest listing(s). Listings are untrusted; no package is installed or connected automatically." },
                        onFailure = { "Public MCP Registry unavailable: " + (it.message ?: it.javaClass.simpleName).take(180) }
                    ) else mutableState.value.publicRegistryMessage
                )
            } catch (cancelled: CancellationException) {
                mutableState.value = mutableState.value.copy(busy = false, message = "Marketplace refresh cancelled.")
                throw cancelled
            } catch (failure: Exception) {
                mutableState.value = mutableState.value.copy(
                    busy = false,
                    message = "Marketplace refresh failed: " +
                        (failure.message ?: failure.javaClass.simpleName).take(240)
                )
            }
        }
    }

    /**
     * Converts an owner-reviewed public listing into an encrypted MCP connector.
     * Registry metadata never becomes an executable manifest or grants permissions.
     */
    fun connectPublicListing(
        listing: PublicMcpServerListing,
        endpoint: String,
        toolIdsText: String,
        oauthClientId: String,
        oauthClientMetadataUrl: String,
        allowPersonalData: Boolean
    ) {
        if (mutableState.value.busy) return
        val appContext = applicationContext
        val mcp = mcpServerManager
        if (appContext == null || mcp == null) {
            mutableState.value = mutableState.value.copy(
                message = "Public connector onboarding is not configured in this application build."
            )
            return
        }
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(
                busy = true,
                message = "Validating the selected publisher endpoint and owner-approved tool scope…"
            )
            var prepared: com.deadshot.ai.core.plugins.PreparedPublicMcpConnection? = null
            var authorizationStarted = false
            try {
                val preparedConnection = withContext(Dispatchers.IO) {
                    val selected = PublicMcpServerOnboarding.prepare(
                        listing = listing,
                        endpoint = endpoint,
                        toolIdsText = toolIdsText,
                        oauthClientId = oauthClientId,
                        oauthClientMetadataUrl = oauthClientMetadataUrl,
                        allowPersonalData = allowPersonalData
                    )
                    require(mcp.configurations().none { it.serverId == selected.serverId }) {
                        "This public connector is already configured. Manage or reconnect it from Settings → Integrations → Connectors."
                    }
                    mcp.approveAndSave(
                        serverId = selected.serverId,
                        endpoint = selected.endpoint,
                        bearerToken = "",
                        approvedToolIds = selected.approvedToolIds,
                        readOnlyToolIds = emptySet(),
                        lowRiskToolIds = emptySet(),
                        allowPersonalData = selected.allowPersonalData
                    )
                    selected
                }
                prepared = preparedConnection
                val intent = Intent(appContext, McpOAuthAuthorizationActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    putExtra(McpOAuthAuthorizationActivity.EXTRA_SERVER_ID, preparedConnection.serverId)
                    putExtra(McpOAuthAuthorizationActivity.EXTRA_ENDPOINT, preparedConnection.endpoint)
                    putExtra(McpOAuthAuthorizationActivity.EXTRA_CLIENT_ID, preparedConnection.oauthClientId)
                    putExtra(
                        McpOAuthAuthorizationActivity.EXTRA_CLIENT_METADATA_URL,
                        preparedConnection.oauthClientMetadataUrl
                    )
                    putExtra(McpOAuthAuthorizationActivity.EXTRA_REMOVE_CONFIGURATION_ON_FAILURE, true)
                }
                appContext.startActivity(intent)
                authorizationStarted = true
                mutableState.value = mutableState.value.copy(
                    items = safeSearch(mutableState.value.query),
                    busy = false,
                    message = "Owner allowlist saved for ${listing.title}. Complete PKCE OAuth in the system browser. All selected tools remain high-risk until individually approved; personal-data sharing is ${if (allowPersonalData) "explicitly enabled" else "disabled"}."
                )
            } catch (cancelled: CancellationException) {
                prepared?.let { saved ->
                    if (!authorizationStarted) {
                        withContext(NonCancellable + Dispatchers.IO) { runCatching { mcp.remove(saved.serverId) } }
                    }
                }
                mutableState.value = mutableState.value.copy(
                    busy = false,
                    message = "Public connector onboarding cancelled. No OAuth token was stored unless system-browser authorization had already started."
                )
                throw cancelled
            } catch (failure: Exception) {
                prepared?.let { saved ->
                    if (!authorizationStarted) {
                        withContext(NonCancellable + Dispatchers.IO) { runCatching { mcp.remove(saved.serverId) } }
                    }
                }
                mutableState.value = mutableState.value.copy(
                    busy = false,
                    items = safeSearch(mutableState.value.query),
                    message = "Public connector was not connected: " +
                        (failure.message ?: failure.javaClass.simpleName).take(240)
                )
            }
        }
    }

    /**
     * Imports an owner-selected OpenAPI JSON document. The file is read with a strict
     * byte/character ceiling; the API key is immediately stored in the encrypted vault.
     */
    fun importOpenApiDocument(uri: Uri, apiKey: String, allowPersonalData: Boolean) {
        if (mutableState.value.busy) return
        val context = applicationContext
        val catalog = nativeOpenApiCatalog
        if (context == null || catalog == null) {
            mutableState.value = mutableState.value.copy(
                message = "Native OpenAPI import is not configured in this application build."
            )
            return
        }
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(
                busy = true,
                message = "Reading and validating the owner-selected OpenAPI document…"
            )
            try {
                val document = withContext(Dispatchers.IO) {
                    val input = context.contentResolver.openInputStream(uri)
                        ?: throw IllegalStateException("Android could not open the selected OpenAPI document.")
                    input.use { stream ->
                        val reader = stream.bufferedReader(Charsets.UTF_8)
                        val result = StringBuilder()
                        val buffer = CharArray(8 * 1024)
                        while (true) {
                            val count = reader.read(buffer)
                            if (count < 0) break
                            require(result.length + count <= 512 * 1024) {
                                "OpenAPI document exceeds the 512 KiB import limit."
                            }
                            result.append(buffer, 0, count)
                        }
                        result.toString()
                    }
                }
                val query = mutableState.value.query
                val (manifest, refreshedItems) = withContext(Dispatchers.IO) {
                    val imported = catalog.importDocument(document, apiKey, allowPersonalData)
                    manager.refreshCatalog()
                    imported to manager.search(query)
                }
                mutableState.value = mutableState.value.copy(
                    items = refreshedItems,
                    busy = false,
                    message = "Imported ${manifest.displayName} with ${manifest.toolIds.size} allowlisted API operations. Review exact permissions, then Install and Enable."
                )
            } catch (cancelled: CancellationException) {
                mutableState.value = mutableState.value.copy(
                    busy = false,
                    message = "OpenAPI import cancelled. The connector was not enabled."
                )
                throw cancelled
            } catch (failure: Exception) {
                mutableState.value = mutableState.value.copy(
                    busy = false,
                    items = safeSearch(mutableState.value.query),
                    message = "OpenAPI import rejected: " +
                        (failure.message ?: failure.javaClass.simpleName).take(240)
                )
            }
        }
    }

    fun connect(pluginId: String, approvedPermissions: Set<String>) =
        runLifecycleAction("Plugin connection failed") {
            val item = requireNotNull(manager.search("").firstOrNull { it.manifest.id == pluginId }) {
                "This app is no longer available in the marketplace. Refresh and try again."
            }
            require(approvedPermissions == item.manifest.requiredPermissionIds) {
                "Selected permissions must exactly match this app's declared permission set."
            }
            if (item.installed == null) manager.install(pluginId, approvedPermissions)
            manager.enable(pluginId)
        }

    fun install(pluginId: String, approvedPermissions: Set<String>) = runLifecycleAction("Plugin install failed") {
        val item = requireNotNull(manager.search("").firstOrNull { it.manifest.id == pluginId }) {
            "Plugin listing is no longer available. Refresh the catalog."
        }
        require(approvedPermissions == item.manifest.requiredPermissionIds) {
            "The owner must explicitly approve the complete exact permission set shown in the confirmation dialog."
        }
        manager.install(pluginId, approvedPermissions)
    }

    fun enable(pluginId: String) = runLifecycleAction("Plugin activation failed") {
        manager.enable(pluginId)
    }

    fun disable(pluginId: String) = runLifecycleAction("Plugin disable failed") {
        manager.disable(pluginId)
    }

    fun update(pluginId: String, approvedPermissions: Set<String>) = runLifecycleAction("Plugin update failed") {
        val item = requireNotNull(manager.search("").firstOrNull { it.manifest.id == pluginId }) {
            "Updated plugin manifest is unavailable. Refresh the catalog."
        }
        require(approvedPermissions == item.manifest.requiredPermissionIds) {
            "The owner must explicitly re-approve the complete exact permission set shown for this update."
        }
        manager.update(pluginId, approvedPermissions)
    }

    fun uninstall(pluginId: String) = runLifecycleAction("Plugin uninstall failed") {
        manager.uninstall(pluginId)
    }

    private suspend fun safeSearch(query: String): List<PluginMarketplaceItem> =
        withContext(Dispatchers.IO) {
            runCatching { manager.search(query) }.getOrDefault(emptyList())
        }

    private fun runLifecycleAction(failurePrefix: String, action: suspend () -> Any) {
        if (mutableState.value.busy) return
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(busy = true, message = null)
            try {
                val query = mutableState.value.query
                val (items, availabilityError) = withContext(Dispatchers.IO) {
                    action()
                    manager.search(query) to manager.registryAvailabilityError()
                }
                mutableState.value = mutableState.value.copy(
                    items = items,
                    busy = false,
                    message = availabilityError ?: "Plugin lifecycle action completed."
                )
            } catch (cancelled: CancellationException) {
                mutableState.value = mutableState.value.copy(
                    busy = false,
                    message = "Plugin action cancelled; review its current state."
                )
                throw cancelled
            } catch (failure: Exception) {
                mutableState.value = mutableState.value.copy(
                    busy = false,
                    items = safeSearch(mutableState.value.query),
                    message = "$failurePrefix: " +
                        (failure.message ?: failure.javaClass.simpleName).take(240)
                )
            }
        }
    }

}
