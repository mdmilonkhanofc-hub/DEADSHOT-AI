package com.deadshot.ai.ui

import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.deadshot.ai.core.plugins.PluginMarketplaceItem
import com.deadshot.ai.core.plugins.PluginMarketplaceManager
import com.deadshot.ai.core.plugins.OfficialMcpRegistryClient
import com.deadshot.ai.core.plugins.PublicMcpServerListing
import com.deadshot.ai.core.plugins.PublicMcpServerOnboarding
import com.deadshot.ai.core.mcp.McpServerManager
import com.deadshot.ai.core.mcp.McpOAuthAuthorizationActivity
import com.deadshot.ai.core.mcp.McpOAuthDiscoveryClient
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
                            publicRegistryMessage = "Additional app directory: publisher listings are untrusted metadata; connect only through verified app-managed sign-in."
                        )
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    if (publicGeneration == publicSearchGeneration) {
                        mutableState.value = mutableState.value.copy(
                            publicRegistryMessage = "Additional app directory unavailable: " +
                                (failure.message ?: failure.javaClass.simpleName).take(180)
                        )
                    }
                }
            }
        } else {
            mutableState.value = mutableState.value.copy(
                publicListings = emptyList(),
                publicRegistryMessage = "Type at least three characters to search additional apps and services."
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
                        "No app integrations matched this search. Try another app or refresh the marketplace."
                    } else {
                        "Plugin catalog and connected app registry refreshed."
                    },
                    publicRegistryMessage = if (latestQueryUnchanged) publicResults.fold(
                        onSuccess = { "Additional app directory returned " + it.size + " active listing(s). Connectable services use app-managed authorization and automatic tool discovery." },
                        onFailure = { "Additional app directory unavailable: " + (it.message ?: it.javaClass.simpleName).take(180) }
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
     * Checks the selected listing's advertised endpoint using the same pinned HTTPS,
     * RFC 9728/RFC 8414 and PKCE validation used by the actual authorization flow.
     * A public registry entry never receives a Connect action until this check succeeds.
     */
    fun checkPublicListingConnection(listing: PublicMcpServerListing) {
        if (mutableState.value.busy) return
        val endpoint = listing.remoteEndpoints.firstOrNull()
        if (endpoint == null) {
            updatePublicListing(listing) {
                it.copy(
                    authorizationChecked = true,
                    supportsManagedAuthorization = false,
                    authorizationCheckMessage = "This app does not publish a supported HTTPS connection endpoint."
                )
            }
            mutableState.value = mutableState.value.copy(
                message = "This app cannot be connected automatically because it has no supported endpoint."
            )
            return
        }
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(
                busy = true,
                message = "Checking the publisher's official sign-in support…"
            )
            try {
                val candidate = withContext(Dispatchers.IO) {
                    PublicMcpServerOnboarding.prepareAutomatically(
                        listing = listing,
                        allowPersonalData = false
                    )
                }
                val discovery = withContext(Dispatchers.IO) {
                    McpOAuthDiscoveryClient().discover(candidate.endpoint)
                }
                val supported = discovery.clientIdMetadataDocumentSupported
                val statusMessage = if (supported) {
                    "Official sign-in verified. You can connect this app through its authorization page."
                } else {
                    "This service does not support the required managed public-app sign-in. It remains discovery-only."
                }
                updatePublicListing(listing) {
                    it.copy(
                        authorizationChecked = true,
                        supportsManagedAuthorization = supported,
                        authorizationCheckMessage = statusMessage
                    )
                }
                mutableState.value = mutableState.value.copy(
                    busy = false,
                    message = statusMessage
                )
            } catch (cancelled: CancellationException) {
                mutableState.value = mutableState.value.copy(
                    busy = false,
                    message = "App sign-in capability check cancelled."
                )
                throw cancelled
            } catch (failure: Exception) {
                val message = "Official sign-in could not be verified: " +
                    (failure.message ?: failure.javaClass.simpleName).take(180)
                updatePublicListing(listing) {
                    it.copy(
                        authorizationChecked = true,
                        supportsManagedAuthorization = false,
                        authorizationCheckMessage = message
                    )
                }
                mutableState.value = mutableState.value.copy(
                    busy = false,
                    message = message
                )
            }
        }
    }

    private fun updatePublicListing(
        selected: PublicMcpServerListing,
        transform: (PublicMcpServerListing) -> PublicMcpServerListing
    ) {
        mutableState.value = mutableState.value.copy(
            publicListings = mutableState.value.publicListings.map { current ->
                if (current.name == selected.name && current.version == selected.version) {
                    transform(current)
                } else {
                    current
                }
            }
        )
    }

    /**
     * One-click app connection. DEADSHOT selects the advertised endpoint, validates
     * its OAuth discovery metadata, opens the provider's official sign-in flow, then
     * discovers and installs tools automatically after consent.
     */
    fun connectPublicListing(
        listing: PublicMcpServerListing,
        allowPersonalData: Boolean
    ) {
        if (mutableState.value.busy) return
        if (!listing.authorizationChecked || !listing.supportsManagedAuthorization) {
            mutableState.value = mutableState.value.copy(
                message = "Check and verify this app's official sign-in support before connecting."
            )
            return
        }
        val appContext = applicationContext
        val mcp = mcpServerManager
        if (appContext == null || mcp == null) {
            mutableState.value = mutableState.value.copy(
                message = "Managed app authorization is not configured in this build."
            )
            return
        }
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(
                busy = true,
                message = "Validating the app's official sign-in and connection metadata…"
            )
            var prepared: com.deadshot.ai.core.plugins.PreparedPublicMcpConnection? = null
            var authorizationStarted = false
            try {
                val selected = withContext(Dispatchers.IO) {
                    val candidate = PublicMcpServerOnboarding.prepareAutomatically(
                        listing = listing,
                        allowPersonalData = allowPersonalData
                    )
                    val discovery = McpOAuthDiscoveryClient().discover(candidate.endpoint)
                    require(discovery.clientIdMetadataDocumentSupported) {
                        "This service does not support managed public-app authorization yet. Manual endpoint or client setup is not offered."
                    }
                    require(mcp.configurations().none { it.serverId == candidate.serverId }) {
                        "This app is already connected. Refresh the Plugin Marketplace."
                    }
                    candidate
                }
                prepared = selected
                withContext(Dispatchers.IO) {
                    mcp.approveAndSave(
                        serverId = selected.serverId,
                        endpoint = selected.endpoint,
                        bearerToken = "",
                        approvedToolIds = emptySet(),
                        readOnlyToolIds = emptySet(),
                        lowRiskToolIds = emptySet(),
                        allowPersonalData = selected.allowPersonalData
                    )
                }
                val intent = Intent(appContext, McpOAuthAuthorizationActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    putExtra(McpOAuthAuthorizationActivity.EXTRA_SERVER_ID, selected.serverId)
                    putExtra(McpOAuthAuthorizationActivity.EXTRA_ENDPOINT, selected.endpoint)
                    putExtra(McpOAuthAuthorizationActivity.EXTRA_CLIENT_ID, selected.oauthClientId)
                    putExtra(
                        McpOAuthAuthorizationActivity.EXTRA_CLIENT_METADATA_URL,
                        selected.oauthClientMetadataUrl
                    )
                    putExtra(McpOAuthAuthorizationActivity.EXTRA_REMOVE_CONFIGURATION_ON_FAILURE, true)
                }
                appContext.startActivity(intent)
                authorizationStarted = true
                mutableState.value = mutableState.value.copy(
                    busy = false,
                    message = "Opening official sign-in for ${listing.title}. After consent, DEADSHOT will discover the app's tools and add it to your Plugins automatically."
                )
            } catch (cancelled: CancellationException) {
                prepared?.let { saved ->
                    if (!authorizationStarted) {
                        withContext(NonCancellable + Dispatchers.IO) {
                            runCatching { mcp.remove(saved.serverId) }
                        }
                    }
                }
                mutableState.value = mutableState.value.copy(
                    busy = false,
                    message = "App connection cancelled. No manual connector configuration was created."
                )
                throw cancelled
            } catch (failure: Exception) {
                prepared?.let { saved ->
                    if (!authorizationStarted) {
                        withContext(NonCancellable + Dispatchers.IO) {
                            runCatching { mcp.remove(saved.serverId) }
                        }
                    }
                }
                mutableState.value = mutableState.value.copy(
                    busy = false,
                    items = safeSearch(mutableState.value.query),
                    message = "App connection was not started: " +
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
