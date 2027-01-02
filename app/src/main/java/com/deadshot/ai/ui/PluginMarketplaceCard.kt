package com.deadshot.ai.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts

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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.deadshot.ai.core.plugins.InstalledPlugin
import com.deadshot.ai.core.plugins.PluginLifecycleState
import com.deadshot.ai.core.plugins.PluginMarketplaceItem
import com.deadshot.ai.core.plugins.PluginTransport
import com.deadshot.ai.core.plugins.PublicMcpServerListing

private enum class PluginAction { INSTALL, UPDATE, UNINSTALL }
private data class PendingPluginAction(
    val pluginId: String,
    val action: PluginAction,
    val permissions: Set<String> = emptySet(),
    val selectedPermissions: Set<String> = emptySet()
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
    onInstall: (String, Set<String>) -> Unit,
    onEnable: (String) -> Unit,
    onDisable: (String) -> Unit,
    onUpdate: (String, Set<String>) -> Unit,
    onUninstall: (String) -> Unit,
    onConnectPublicListing: (PublicMcpServerListing, String, String, String, String, Boolean) -> Unit,
    onImportOpenApi: (Uri, String, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingAction by remember { mutableStateOf<PendingPluginAction?>(null) }
    var pendingPublicConnection by remember { mutableStateOf<PendingPublicMcpConnection?>(null) }
    var selectedOpenApiUri by remember { mutableStateOf<Uri?>(null) }
    var openApiKey by remember { mutableStateOf("") }
    var allowOpenApiPersonalData by remember { mutableStateOf(false) }
    var showOpenApiImport by remember { mutableStateOf(false) }
    val openApiPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            selectedOpenApiUri = uri
            showOpenApiImport = true
        }
    }

    Card(modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("PLUGIN MARKETPLACE", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "Configured connectors and public MCP Registry listings are separate. Public metadata is untrusted; no listing is installed, downloaded, executed or connected automatically.",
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
                OutlinedButton(
                    onClick = { openApiPicker.launch(arrayOf("application/json", "application/vnd.oai.openapi+json")) },
                    enabled = !state.busy
                ) { Text("Import OpenAPI") }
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
            Text("CONFIGURED / BUILT-IN PROVIDERS", style = MaterialTheme.typography.labelLarge)
            if (state.items.isEmpty()) {
                Text("No matching configured connectors or built-in providers.", style = MaterialTheme.typography.bodyMedium)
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
            }
            Text("PUBLIC MCP REGISTRY", style = MaterialTheme.typography.labelLarge)
            Text(state.publicRegistryMessage ?: "Read-only search of active latest public MCP listings.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (state.publicListings.isEmpty()) {
                Text("No public listings match this search.", style = MaterialTheme.typography.bodySmall)
            } else {
                state.publicListings.take(30).forEach { listing ->
                    PublicMcpServerListingCard(listing) {
                        pendingPublicConnection = PendingPublicMcpConnection(
                            listing = listing,
                            endpoint = listing.remoteEndpoints.firstOrNull().orEmpty()
                        )
                    }
                }
                if (state.publicListings.size > 30) {
                    Text("Showing 30 of ${state.publicListings.size} public listings. Refine the search to narrow the list.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    if (showOpenApiImport) {
        AlertDialog(
            onDismissRequest = {
                if (!state.busy) {
                    showOpenApiImport = false
                    openApiKey = ""
                    allowOpenApiPersonalData = false
                    selectedOpenApiUri = null
                }
            },
            title = { Text("Import native OpenAPI connector") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        selectedOpenApiUri?.lastPathSegment?.take(120) ?: "Selected JSON document",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Text(
                        "The file is parsed locally. Only OpenAPI 3.0/3.1 JSON with one public HTTPS server and header API-key/Bearer authentication is accepted. Remote references and publisher code are never executed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = openApiKey,
                        onValueChange = { openApiKey = it.take(8_192) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        label = { Text("API key / Bearer token") }
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Checkbox(
                            checked = allowOpenApiPersonalData,
                            onCheckedChange = { allowOpenApiPersonalData = it },
                            enabled = !state.busy
                        )
                        Text("Allow explicitly approved personal-data transfer", style = MaterialTheme.typography.bodySmall)
                    }
                    Text(
                        "Confidential data is blocked. Non-read-only API operations always require per-call owner approval.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val uri = selectedOpenApiUri
                        if (uri != null) onImportOpenApi(uri, openApiKey, allowOpenApiPersonalData)
                        openApiKey = ""
                        allowOpenApiPersonalData = false
                        showOpenApiImport = false
                        selectedOpenApiUri = null
                    },
                    enabled = !state.busy && selectedOpenApiUri != null && openApiKey.length >= 8
                ) { Text("Validate & import") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showOpenApiImport = false
                        openApiKey = ""
                        allowOpenApiPersonalData = false
                        selectedOpenApiUri = null
                    },
                    enabled = !state.busy
                ) { Text("Cancel") }
            }
        )
    }

    val publicPending = pendingPublicConnection
    if (publicPending != null) {
        PublicMcpConnectDialog(
            pending = publicPending,
            busy = state.busy,
            onChange = { pendingPublicConnection = it },
            onDismiss = { pendingPublicConnection = null },
            onConfirm = {
                onConnectPublicListing(
                    publicPending.listing,
                    publicPending.endpoint,
                    publicPending.toolIdsText,
                    publicPending.oauthClientId,
                    publicPending.oauthClientMetadataUrl,
                    publicPending.allowPersonalData
                )
                pendingPublicConnection = null
            }
        )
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
                append("Select every required permission below. Installation records the manifest only and leaves the plugin disabled until you enable it.")
                pending.permissions.sorted().forEach { append("\n• ").append(permissionLabel(it)) }
            }
            PluginAction.UPDATE -> buildString {
                append("Select the complete required permission set again. The runtime will be disabled after this update and must be enabled again.")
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
                    if (pending.action != PluginAction.UNINSTALL) {
                        pending.permissions.sorted().forEach { permission ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Checkbox(
                                    checked = permission in pending.selectedPermissions,
                                    onCheckedChange = { checked ->
                                        val selected = if (checked) pending.selectedPermissions + permission
                                            else pending.selectedPermissions - permission
                                        pendingAction = pending.copy(selectedPermissions = selected)
                                    },
                                    enabled = !state.busy
                                )
                                Text(permissionLabel(permission), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        Text("Every manifest-required permission must be checked. Otherwise the action is blocked.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        when (pending.action) {
                            PluginAction.INSTALL -> onInstall(pending.pluginId, pending.selectedPermissions)
                            PluginAction.UPDATE -> onUpdate(pending.pluginId, pending.selectedPermissions)
                            PluginAction.UNINSTALL -> onUninstall(pending.pluginId)
                        }
                        pendingAction = null
                    },
                    enabled = !state.busy && (
                        pending.action == PluginAction.UNINSTALL ||
                            pending.selectedPermissions == pending.permissions
                    )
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

private data class PendingPublicMcpConnection(
    val listing: PublicMcpServerListing,
    val endpoint: String,
    val toolIdsText: String = "",
    val oauthClientId: String = "",
    val oauthClientMetadataUrl: String = "",
    val allowPersonalData: Boolean = false
)

@Composable
private fun PublicMcpServerListingCard(listing: PublicMcpServerListing, onConnect: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(listing.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(listing.name + " · " + listing.version + " · " + listing.status, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(listing.description, style = MaterialTheme.typography.bodySmall)
            Text("Publisher namespace: " + listing.publisherNamespace, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            listing.remoteEndpoints.forEach { endpoint ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(endpoint, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { clipboard.setText(AnnotatedString(endpoint)) }) { Text("Copy") }
                }
            }
            Text("Untrusted public metadata. Publisher identity, tool schema, package hash and OAuth identity are not verified by this listing.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
            Text("Verify publisher and endpoint independently. Select only a listed HTTPS endpoint and enter exact tool IDs you have reviewed. No publisher code is downloaded or executed.", style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = onConnect, enabled = listing.remoteEndpoints.isNotEmpty()) { Text("Review & connect") }
        }
    }
}

@Composable
private fun PublicMcpConnectDialog(
    pending: PendingPublicMcpConnection,
    busy: Boolean,
    onChange: (PendingPublicMcpConnection) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val endpointIsListed = pending.endpoint in pending.listing.remoteEndpoints
    val hasOAuthClient = pending.oauthClientId.isNotBlank() || pending.oauthClientMetadataUrl.isNotBlank()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Review public MCP connection") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(pending.listing.title, style = MaterialTheme.typography.titleSmall)
                Text("Public registry details are untrusted. Verify the publisher independently. This flow saves an encrypted connector configuration and then opens system-browser PKCE OAuth. Tools remain unavailable until OAuth succeeds.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    value = pending.endpoint,
                    onValueChange = { onChange(pending.copy(endpoint = it.take(2_000))) },
                    label = { Text("Published HTTPS endpoint") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    isError = !endpointIsListed
                )
                Text(
                    if (endpointIsListed) "Endpoint matches one advertised by the registry."
                    else "Choose an endpoint exactly as listed in this registry entry.",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (endpointIsListed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
                )
                OutlinedTextField(
                    value = pending.toolIdsText,
                    onValueChange = { onChange(pending.copy(toolIdsText = it.take(12_000))) },
                    label = { Text("Exact remote tool IDs to allow") },
                    placeholder = { Text("example.read_profile, example.search") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 4
                )
                Text("The listing does not verify remote tool schemas. Enter only tool IDs you have independently reviewed. Every selected tool is high-risk by default and requires owner approval at execution.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    value = pending.oauthClientId,
                    onValueChange = { onChange(pending.copy(oauthClientId = it.take(2_048))) },
                    label = { Text("OAuth public client ID (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = pending.oauthClientMetadataUrl,
                    onValueChange = { onChange(pending.copy(oauthClientMetadataUrl = it.take(2_048))) },
                    label = { Text("OAuth Client ID Metadata URL (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Text("Provide a pre-registered public client ID, or a Client ID Metadata URL supported by the server. Client secrets are not accepted or stored.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Checkbox(
                        checked = pending.allowPersonalData,
                        onCheckedChange = { onChange(pending.copy(allowPersonalData = it)) },
                        enabled = !busy
                    )
                    Text("Allow this connector to receive personal data", style = MaterialTheme.typography.bodySmall)
                }
                Text("Off by default. Leave unchecked unless this connector genuinely requires owner-approved personal data.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !busy && endpointIsListed && pending.toolIdsText.isNotBlank() && hasOAuthClient
            ) { Text("Save scope & start OAuth") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } }
    )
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
