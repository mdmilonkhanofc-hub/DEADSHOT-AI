package com.deadshot.ai.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.deadshot.ai.core.plugins.PluginMarketplaceItem
import com.deadshot.ai.core.plugins.PluginMarketplaceManager
import com.deadshot.ai.core.plugins.OfficialMcpRegistryClient
import com.deadshot.ai.core.plugins.PublicMcpServerListing
import kotlinx.coroutines.Job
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
    private val publicRegistry: OfficialMcpRegistryClient = OfficialMcpRegistryClient()
) : ViewModel() {
    private var publicSearchJob: Job? = null
    private var publicSearchGeneration = 0L
    private val mutableState = MutableStateFlow(PluginMarketplaceUiState())
    val state = mutableState.asStateFlow()

    init {
        refresh()
    }

    fun setQuery(value: String) {
        val next = value.take(120)
        val search = runCatching { manager.search(next) }
        mutableState.value = mutableState.value.copy(
            query = next,
            items = search.getOrDefault(emptyList()),
            publicListings = filterPublicListings(mutableState.value.publicListings, next),
            message = search.exceptionOrNull()?.let {
                "Plugin registry unavailable: " + (it.message ?: it.javaClass.simpleName).take(220)
            } ?: mutableState.value.message
        )
        publicSearchJob?.cancel()
        val generation = ++publicSearchGeneration
        if (next.isBlank() || next.trim().length >= 3) {
            publicSearchJob = viewModelScope.launch {
                try {
                    val found = publicRegistry.discover(next)
                    if (generation == publicSearchGeneration) {
                        mutableState.value = mutableState.value.copy(
                            publicListings = found,
                            publicRegistryMessage = "Official MCP Registry: read-only discovery. Listings are untrusted and are not installed or connected automatically."
                        )
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    if (generation == publicSearchGeneration) {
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
                val items = manager.refreshCatalog()
                val publicResults = runCatching { publicRegistry.discover(query) }
                mutableState.value = mutableState.value.copy(
                    items = manager.search(query),
                    publicListings = publicResults.getOrDefault(emptyList()),
                    busy = false,
                    message = if (items.isEmpty()) {
                        "No configured/native plugin providers were returned. Public discovery results are listed separately below."
                    } else {
                        "Configured MCP/native provider catalog refreshed."
                    },
                    publicRegistryMessage = publicResults.fold(
                        onSuccess = { "Official MCP Registry returned " + it.size + " active latest listing(s). Listings are untrusted; no package is installed or connected automatically." },
                        onFailure = { "Public MCP Registry unavailable: " + (it.message ?: it.javaClass.simpleName).take(180) }
                    )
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

    private fun safeSearch(query: String): List<PluginMarketplaceItem> =
        runCatching { manager.search(query) }.getOrDefault(emptyList())

    private fun runLifecycleAction(failurePrefix: String, action: suspend () -> Any) {
        if (mutableState.value.busy) return
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(busy = true, message = null)
            try {
                action()
                mutableState.value = mutableState.value.copy(
                    items = safeSearch(mutableState.value.query),
                    busy = false,
                    message = if (manager.registryAvailabilityError() != null) {
                        manager.registryAvailabilityError()
                    } else "Plugin lifecycle action completed."
                )
            } catch (cancelled: CancellationException) {
                mutableState.value = mutableState.value.copy(
                    busy = false,
                    items = safeSearch(mutableState.value.query),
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
