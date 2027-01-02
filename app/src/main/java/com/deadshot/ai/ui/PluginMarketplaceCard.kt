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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import com.deadshot.ai.core.plugins.PublicMcpServerListing

private enum class PendingPluginAction { CONNECT, UPDATE, UNINSTALL }

private data class PendingPluginPermissionReview(
    val pluginId: String,
    val action: PendingPluginAction,
    val permissions: Set<String>,
    val selectedPermissions: Set<String> = emptySet()
)

/** One user-facing app marketplace. Protocols and account adapters remain internal. */
@Composable
fun PluginMarketplaceCard(
    state: PluginMarketplaceUiState,
    onQuery: (String) -> Unit,
    onRefresh: () -> Unit,
    onConnect: (String, Set<String>) -> Unit,
    onEnable: (String) -> Unit,
    onDisable: (String) -> Unit,
    onUpdate: (String, Set<String>) -> Unit,
    onUninstall: (String) -> Unit,
    onCheckPublicListingConnection: (PublicMcpServerListing) -> Unit,
    onConnectPublicListing: (PublicMcpServerListing, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingReview by remember { mutableStateOf<PendingPluginPermissionReview?>(null) }
    var pendingPublicConnection by remember { mutableStateOf<PublicMcpServerListing?>(null) }
    var allowPublicPersonalData by remember { mutableStateOf(false) }

    Card(modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("PLUGIN MARKETPLACE", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "Find supported apps and services here. Connect starts the provider-managed sign-in flow; after you approve access, DEADSHOT configures supported tools automatically. No manual server, API key or plugin setup is required.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = state.query,
                onValueChange = onQuery,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Search apps, services or tools") }
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onRefresh, enabled = !state.busy) { Text("Refresh marketplace") }
                if (state.busy) {
                    CircularProgressIndicator(Modifier.padding(start = 4.dp).width(22.dp), strokeWidth = 2.dp)
                }
            }
            state.message?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("SUPPORTED APPS", style = MaterialTheme.typography.labelLarge)
            if (state.items.isEmpty()) {
                Text("No supported app matches this search. Refresh the marketplace or try another name.")
            } else {
                state.items.take(60).forEach { item ->
                    PluginMarketplaceItemCard(
                        item = item,
                        busy = state.busy,
                        onConnect = {
                            pendingReview = PendingPluginPermissionReview(
                                item.manifest.id,
                                PendingPluginAction.CONNECT,
                                item.manifest.requiredPermissionIds
                            )
                        },
                        onUpdate = {
                            pendingReview = PendingPluginPermissionReview(
                                item.manifest.id,
                                PendingPluginAction.UPDATE,
                                item.manifest.requiredPermissionIds
                            )
                        },
                        onEnable = { onEnable(item.manifest.id) },
                        onDisable = { onDisable(item.manifest.id) },
                        onUninstall = {
                            pendingReview = PendingPluginPermissionReview(
                                item.manifest.id,
                                PendingPluginAction.UNINSTALL,
                                emptySet()
                            )
                        }
                    )
                }
            }

            if (state.publicListings.isNotEmpty()) {
                Text("COMMUNITY APP DIRECTORY", style = MaterialTheme.typography.labelLarge)
                Text(
                    "Directory results are discovery metadata only. A Connect action appears only after the provider has a verified app-managed sign-in and runtime. You never need to enter endpoints, API keys or tool IDs.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                state.publicListings.take(30).forEach { listing ->
                    CommunityListingCard(
                        listing = listing,
                        busy = state.busy,
                        onCheckAuthorization = { onCheckPublicListingConnection(listing) },
                        onConnect = {
                            allowPublicPersonalData = false
                            pendingPublicConnection = listing
                        }
                    )
                }
                if (state.publicListings.size > 30) {
                    Text("Showing 30 of ${state.publicListings.size} listings. Refine the search to narrow the results.", style = MaterialTheme.typography.labelSmall)
                }
            }
            state.publicRegistryMessage?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    val publicConnection = pendingPublicConnection
    if (publicConnection != null) {
        AlertDialog(
            onDismissRequest = { if (!state.busy) pendingPublicConnection = null },
            title = { Text("Connect ${publicConnection.title}?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "DEADSHOT verified the publisher's official sign-in metadata. Continue to the service's authorization page and approve only the access you need.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Checkbox(
                            checked = allowPublicPersonalData,
                            onCheckedChange = { allowPublicPersonalData = it },
                            enabled = !state.busy
                        )
                        Text(
                            "Allow this app to receive owner-approved personal data. Leave unchecked for the least-privilege default.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !state.busy,
                    onClick = {
                        onConnectPublicListing(publicConnection, allowPublicPersonalData)
                        pendingPublicConnection = null
                    }
                ) { Text("Continue to official sign-in") }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingPublicConnection = null },
                    enabled = !state.busy
                ) { Text("Cancel") }
            }
        )
    }

    val pending = pendingReview
    if (pending != null) {
        val item = state.items.firstOrNull { it.manifest.id == pending.pluginId }
        val uninstall = pending.action == PendingPluginAction.UNINSTALL
        val update = pending.action == PendingPluginAction.UPDATE
        AlertDialog(
            onDismissRequest = { if (!state.busy) pendingReview = null },
            title = {
                Text(when {
                    uninstall -> "Disconnect app"
                    update -> "Review app update"
                    else -> "Connect app"
                })
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(item?.manifest?.displayName ?: pending.pluginId, fontWeight = FontWeight.SemiBold)
                    Text(
                        when {
                            uninstall -> "This removes the local plugin connection and stored connected-app credentials where supported. Provider-side data is not deleted."
                            update -> "Review the exact permissions required by this update. Saved permissions are never widened silently."
                            else -> "Review the access this app requests. After approval, supported provider sign-in and configuration are handled by DEADSHOT."
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (!uninstall) {
                        if (pending.permissions.isEmpty()) {
                            Text("This app declares no additional permissions.", style = MaterialTheme.typography.bodySmall)
                        }
                        pending.permissions.sorted().forEach { permission ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Checkbox(
                                    checked = permission in pending.selectedPermissions,
                                    onCheckedChange = { checked ->
                                        pendingReview = pending.copy(
                                            selectedPermissions = if (checked) pending.selectedPermissions + permission
                                            else pending.selectedPermissions - permission
                                        )
                                    },
                                    enabled = !state.busy
                                )
                                Text(permissionLabel(permission), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        Text(
                            "Every declared permission must be approved. Sensitive write actions retain their own confirmation.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        when (pending.action) {
                            PendingPluginAction.CONNECT -> onConnect(pending.pluginId, pending.selectedPermissions)
                            PendingPluginAction.UPDATE -> onUpdate(pending.pluginId, pending.selectedPermissions)
                            PendingPluginAction.UNINSTALL -> onUninstall(pending.pluginId)
                        }
                        pendingReview = null
                    },
                    enabled = !state.busy && (uninstall || pending.selectedPermissions == pending.permissions)
                ) {
                    Text(when {
                        uninstall -> "Disconnect"
                        update -> "Approve update"
                        else -> "Approve & connect"
                    })
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingReview = null }, enabled = !state.busy) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun CommunityListingCard(
    listing: PublicMcpServerListing,
    busy: Boolean,
    onCheckAuthorization: () -> Unit,
    onConnect: () -> Unit
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(listing.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                listing.name + " · " + listing.version + " · " + listing.status,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(listing.description, style = MaterialTheme.typography.bodySmall)
            Text(
                "Publisher: " + listing.publisherNamespace,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            listing.authorizationCheckMessage?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            when {
                listing.authorizationChecked && listing.supportsManagedAuthorization ->
                    Button(onClick = onConnect, enabled = !busy) { Text("Connect") }
                listing.authorizationChecked ->
                    OutlinedButton(onClick = onCheckAuthorization, enabled = !busy) {
                        Text("Check sign-in again")
                    }
                else ->
                    OutlinedButton(onClick = onCheckAuthorization, enabled = !busy) {
                        Text("Check official sign-in")
                    }
            }
        }
    }
}

@Composable
private fun PluginMarketplaceItemCard(
    item: PluginMarketplaceItem,
    busy: Boolean,
    onConnect: () -> Unit,
    onUpdate: () -> Unit,
    onEnable: () -> Unit,
    onDisable: () -> Unit,
    onUninstall: () -> Unit
) {
    val installed: InstalledPlugin? = item.installed
    val remoteSetupRequired = item.manifest.transport == PluginTransport.REMOTE_MCP && installed == null
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(item.manifest.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    installed?.state?.name ?: "AVAILABLE",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (installed?.state == PluginLifecycleState.ENABLED) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text("${item.manifest.publisher} · ${item.manifest.version}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(item.manifest.description, style = MaterialTheme.typography.bodySmall)
            Text("Tools: " + item.manifest.toolIds.sorted().joinToString(", "), style = MaterialTheme.typography.bodySmall)
            if (item.manifest.requiredPermissionIds.isNotEmpty()) {
                Text(
                    "Access: " + item.manifest.requiredPermissionIds.sorted().joinToString(", "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            installed?.stateMessage?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                when {
                    installed == null && remoteSetupRequired ->
                        OutlinedButton(onClick = {}, enabled = false) { Text("Provider sign-in unavailable") }
                    installed == null ->
                        Button(onClick = onConnect, enabled = !busy) { Text("Connect") }
                    item.updateAvailable ->
                        Button(onClick = onUpdate, enabled = !busy) { Text("Review update") }
                    installed.state == PluginLifecycleState.ENABLED ->
                        OutlinedButton(onClick = onDisable, enabled = !busy) { Text("Disconnect") }
                    else ->
                        Button(onClick = onEnable, enabled = !busy) { Text("Connect") }
                }
                if (installed != null) {
                    Spacer(Modifier.width(2.dp))
                    TextButton(onClick = onUninstall, enabled = !busy) { Text("Remove") }
                }
            }
        }
    }
}

private fun permissionLabel(permissionId: String): String = when (permissionId) {
    "mcp.execute" -> "Use approved app tools"
    "mcp.personal_data" -> "Share owner-approved personal data with this app"
    "github.read" -> "Read GitHub account and repository data"
    "github.write" -> "Create branches, files, issues and pull requests (mutations require approval)"
    "github.private_repositories" -> "Access private repositories and private account data"
    else -> permissionId
}
