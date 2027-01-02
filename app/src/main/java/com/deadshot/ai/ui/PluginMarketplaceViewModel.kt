package com.deadshot.ai.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.deadshot.ai.core.plugins.PluginMarketplaceItem
import com.deadshot.ai.core.plugins.PluginMarketplaceManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class PluginMarketplaceUiState(
    val query: String = "",
    val items: List<PluginMarketplaceItem> = emptyList(),
    val busy: Boolean = false,
    val message: String? = null
)

/** Owner-facing lifecycle controller; all runtime work is delegated to the host plugin manager. */
class PluginMarketplaceViewModel(
    private val manager: PluginMarketplaceManager
) : ViewModel() {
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
            message = search.exceptionOrNull()?.let {
                "Plugin registry unavailable: " + (it.message ?: it.javaClass.simpleName).take(220)
            } ?: mutableState.value.message
        )
    }

    fun refresh() {
        if (mutableState.value.busy) return
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(busy = true, message = null)
            try {
                val items = manager.refreshCatalog()
                mutableState.value = mutableState.value.copy(
                    items = manager.search(mutableState.value.query),
                    busy = false,
                    message = if (items.isEmpty()) {
                        "No plugin providers are currently available. Configure a connector or restore the native provider, then refresh."
                    } else {
                        "Marketplace catalog refreshed from configured MCP connectors."
                    }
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

    fun install(pluginId: String) = runLifecycleAction("Plugin install failed") {
        val item = requireNotNull(manager.search("").firstOrNull { it.manifest.id == pluginId }) {
            "Plugin listing is no longer available. Refresh the catalog."
        }
        manager.install(pluginId, item.manifest.requiredPermissionIds)
    }

    fun enable(pluginId: String) = runLifecycleAction("Plugin activation failed") {
        manager.enable(pluginId)
    }

    fun disable(pluginId: String) = runLifecycleAction("Plugin disable failed") {
        manager.disable(pluginId)
    }

    fun update(pluginId: String) = runLifecycleAction("Plugin update failed") {
        val item = requireNotNull(manager.search("").firstOrNull { it.manifest.id == pluginId }) {
            "Updated plugin manifest is unavailable. Refresh the catalog."
        }
        manager.update(pluginId, item.manifest.requiredPermissionIds)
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
