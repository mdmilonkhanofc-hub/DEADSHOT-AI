package com.deadshot.ai.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.deadshot.ai.core.plugins.InstalledPlugin
import com.deadshot.ai.core.plugins.PluginLifecycleState
import com.deadshot.ai.core.plugins.PluginMarketplaceItem
import com.deadshot.ai.core.plugins.PluginTransport

private enum class PluginAction { INSTALL, UPDATE, UNINSTALL }
private data class PendingPluginAction(
    val pluginId: String,
    val action: PluginAction,
    val permissions: Set<String> = emptySet()
)

/**
 * Marketplace cards render real configured connector and built-in native API catalog entries.
 * No arbitrary marketplace code is downloaded or executed in-process.
 */
@Composable
fun PluginMarketplaceCard(
    state: PluginMarketplaceUiState,
    onQuery: (String) -> Unit,
    onRefresh: () -> Unit,
    onInstall: (String) -> Unit,
    onEnable: (String) -> Unit,
    onDisable: (String) -> Unit,
    onUpdate: (String) -> Unit,
    onUninstall: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingAction by remember { mutableStateOf<PendingPluginAction?>(null) }

    Card(modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("PLUGIN MARKETPLACE", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "Live catalog: MCP connectors already configured and approved by the owner. Add a remote connector in MCP Settings first. Public third-party listings are not enabled in this build.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = state.query,
                onValueChange = onQuery,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Search plugins, publishers or tools") }
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(onClick = onRefresh, enabled = !state.busy) { Text("Refresh catalog") }
                if (state.busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.padding(start = 4.dp).width(22.dp),
                        strokeWidth = 2.dp
                    )
                }
            }
            state.message?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (state.items.isEmpty()) {
                Text(
                    "No matching configured connectors. Connect an MCP server and approve its tool allowlist in Settings.",
                    style = MaterialTheme.typography.bodyMedium
                )
            } else {
                state.items.take(30).forEach { item ->
                    PluginMarketplaceItemCard(
                        item = item,
                        busy = state.busy,
                        onInstall = { pendingAction = PendingPluginAction(item.manifest.id, PluginAction.INSTALL, item.manifest.requiredPermissionIds) },
                        onUpdate = { pendingAction = PendingPluginAction(item.manifest.id, PluginAction.UPDATE, item.manifest.requiredPermissionIds) },
                        onEnable = { onEnable(item.manifest.id) },
                        onDisable = { onDisable(item.manifest.id) },
                        onUninstall = { pendingAction = PendingPluginAction(item.manifest.id, PluginAction.UNINSTALL) }
                    )
                }
                if (state.items.size > 30) {
                    Text(
                        "Showing 30 of ${state.items.size} matching entries. Refine the search to narrow the list.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    val pending = pendingAction
    if (pending != null) {
        val item = state.items.firstOrNull { it.manifest.id == pending.pluginId }
        val title = when (pending.action) {
            PluginAction.INSTALL -> "Review plugin permissions"
            PluginAction.UPDATE -> "Review plugin update"
            PluginAction.UNINSTALL -> "Remove plugin connector"
        }
        val details = when (pending.action) {
            PluginAction.INSTALL -> buildString {
                append("Installing this entry records the manifest only. It will remain disabled until you explicitly enable it. The following permission scopes will be approved:")
                pending.permissions.sorted().forEach { append("\n• ").append(permissionLabel(it)) }
            }
            PluginAction.UPDATE -> buildString {
                append("This update can change tools or permissions. Review and approve the complete new scope. The runtime will be disabled after the update and must be enabled again:")
                pending.permissions.sorted().forEach { append("\n• ").append(permissionLabel(it)) }
            }
            PluginAction.UNINSTALL -> "This removes the installed connector entry, disconnects it, removes its stored connector credential and attempts remote token revocation where supported. This does not delete files at the provider."
        }
        AlertDialog(
            onDismissRequest = { pendingAction = null },
            title = { Text(title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(item?.manifest?.displayName ?: pending.pluginId, fontWeight = FontWeight.SemiBold)
                    Text(details, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        when (pending.action) {
                            PluginAction.INSTALL -> onInstall(pending.pluginId)
                            PluginAction.UPDATE -> onUpdate(pending.pluginId)
                            PluginAction.UNINSTALL -> onUninstall(pending.pluginId)
                        }
                        pendingAction = null
                    },
                    enabled = !state.busy
                ) {
                    Text(
                        when (pending.action) {
                            PluginAction.INSTALL -> "Approve & Install"
                            PluginAction.UPDATE -> "Approve Update"
                            PluginAction.UNINSTALL -> "Uninstall"
                        }
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingAction = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun PluginMarketplaceItemCard(
    item: PluginMarketplaceItem,
    busy: Boolean,
    onInstall: () -> Unit,
    onUpdate: () -> Unit,
    onEnable: () -> Unit,
    onDisable: () -> Unit,
    onUninstall: () -> Unit
) {
    val installed: InstalledPlugin? = item.installed
    Card(Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(item.manifest.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    installed?.state?.name ?: "AVAILABLE",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (installed?.state == PluginLifecycleState.ENABLED) {
                        MaterialTheme.colorScheme.primary
                    } else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                "${item.manifest.publisher} · ${item.manifest.version} · ${item.manifest.endpointHost}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(item.manifest.description, style = MaterialTheme.typography.bodySmall)
            if (item.manifest.transport == PluginTransport.NATIVE_GITHUB) {
                Text(
                    "Account requirement: connect GitHub first in Settings → Integrations → Connectors. " +
                        "This plugin reuses the encrypted GitHub credential already stored by DEADSHOT AI; " +
                        "disabling or uninstalling this plugin does not remove that separate account connection.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                "Tools: " + item.manifest.toolIds.sorted().joinToString(", "),
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                "Permissions: " + item.manifest.requiredPermissionIds.sorted().joinToString(", ") { permissionLabel(it) },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            installed?.stateMessage?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                when {
                    installed == null -> Button(onClick = onInstall, enabled = !busy) { Text("Install") }
                    item.updateAvailable -> Button(onClick = onUpdate, enabled = !busy) { Text("Review update") }
                    installed.state == PluginLifecycleState.ENABLED ->
                        OutlinedButton(onClick = onDisable, enabled = !busy) { Text("Disable") }
                    else -> Button(onClick = onEnable, enabled = !busy) { Text("Enable") }
                }
                if (installed != null) {
                    Spacer(Modifier.width(2.dp))
                    TextButton(onClick = onUninstall, enabled = !busy) { Text("Uninstall") }
                }
            }
        }
    }
}

private fun permissionLabel(permissionId: String): String = when (permissionId) {
    "mcp.execute" -> "Execute approved remote MCP tools"
    "mcp.personal_data" -> "Share owner-approved personal data with an MCP connector"
    "github.read" -> "Read GitHub account and repository metadata"
    "github.write" -> "Create branches, files, issues and pull requests (each mutation requires approval)"
    "github.private_repositories" -> "Access private repositories and private account data"
    else -> permissionId
}
