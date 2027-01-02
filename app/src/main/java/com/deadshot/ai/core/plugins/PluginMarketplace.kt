package com.deadshot.ai.core.plugins

import android.content.Context
import com.deadshot.ai.core.brain.DataSensitivity
import com.deadshot.ai.core.mcp.McpServerManager
import com.deadshot.ai.core.mcp.McpRuntimeMemoryBudget
import com.deadshot.ai.core.mcp.McpAvailableTool
import com.deadshot.ai.core.security.EncryptedRegistryDocumentStore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.security.MessageDigest

enum class PluginTransport { REMOTE_MCP, NATIVE_GITHUB, NATIVE_YOUTUBE, NATIVE_GOOGLE_DRIVE, NATIVE_OPENAPI }

enum class PluginLifecycleState {
    INSTALLED, ENABLED, DISABLED, NEEDS_OWNER_REVIEW, FAILED
}

/** Declarative manifest only. Arbitrary marketplace code is never loaded into the process. */
data class PluginManifest(
    val id: String,
    val displayName: String,
    val description: String,
    val publisher: String,
    val version: String,
    val category: String,
    val transport: PluginTransport,
    val serverId: String,
    val endpointHost: String,
    val toolIds: Set<String>,
    val requiredPermissionIds: Set<String>
) {
    fun validate() {
        require(id.matches(Regex("[a-z][a-z0-9._-]{1,119}"))) { "Plugin ID is invalid." }
        require(displayName.isNotBlank() && displayName.length <= 100)
        require(description.isNotBlank() && description.length <= 1_000)
        require(publisher.isNotBlank() && publisher.length <= 160)
        require(version.matches(Regex("[0-9]+\\.[0-9]+\\.[0-9]+"))) {
            "Plugin version must use semantic x.y.z."
        }
        require(category.matches(Regex("[a-z][a-z0-9._-]{1,48}")))
        require(serverId.matches(Regex("[A-Za-z0-9._-]{3,80}")))
        require(endpointHost.matches(Regex("[A-Za-z0-9.-]{1,253}")))
        require(toolIds.isNotEmpty() && toolIds.size <= 128)
        require(toolIds.all { it.matches(Regex("[A-Za-z0-9_.:-]{1,160}")) })
        require(requiredPermissionIds.isNotEmpty() && requiredPermissionIds.size <= 16)
        require(requiredPermissionIds.all { it.matches(Regex("[a-z][a-z0-9._-]{1,80}")) })
        when (transport) {
            PluginTransport.REMOTE_MCP -> {
                require("mcp.execute" in requiredPermissionIds) {
                    "Remote MCP plugins must declare mcp.execute."
                }
                require(requiredPermissionIds.all { it == "mcp.execute" || it == "mcp.personal_data" }) {
                    "The manifest requests an unsupported MCP permission."
                }
            }
            PluginTransport.NATIVE_GITHUB -> {
                require(id == GitHubNativePluginDefinition.PLUGIN_ID &&
                    serverId == GitHubNativePluginDefinition.SERVER_ID &&
                    endpointHost.equals(GitHubNativePluginDefinition.API_HOST, ignoreCase = true)
                ) { "Native GitHub manifest identity and API host are fixed by the built-in adapter." }
                require("github.read" in requiredPermissionIds) {
                    "Native GitHub plugins must declare read access."
                }
                require(requiredPermissionIds.all {
                    it in setOf("github.read", "github.write", "github.private_repositories")
                }) { "The native GitHub manifest requests an unsupported permission." }
                require(toolIds.all { it in GitHubNativePluginDefinition.allTools }) {
                    "The native GitHub manifest declares an unsupported API operation."
                }
                if (toolIds.any { it in GitHubNativePluginDefinition.writeTools }) {
                    require("github.write" in requiredPermissionIds) {
                        "Native GitHub mutations must declare write access."
                    }
                }
                if (toolIds.any { it in setOf("github.list_repositories", "github.list_branches", "github.read_file") }) {
                    require("github.private_repositories" in requiredPermissionIds) {
                        "Private repository access must be explicitly declared."
                    }
                }
            }
            PluginTransport.NATIVE_YOUTUBE -> {
                val expected = when (id) {
                    NativeYouTubePluginDefinition.READ_PLUGIN_ID -> NativeYouTubePluginDefinition.readManifest
                    NativeYouTubePluginDefinition.ANALYTICS_PLUGIN_ID -> NativeYouTubePluginDefinition.analyticsManifest
                    else -> throw IllegalArgumentException("Native YouTube plugin identity is not registered.")
                }
                require(
                    id == expected.id &&
                        serverId == expected.serverId &&
                        endpointHost.equals(expected.endpointHost, ignoreCase = true) &&
                        publisher == "Google"
                ) { "Native YouTube identity and API host are fixed by the built-in adapter." }
                require(requiredPermissionIds == expected.requiredPermissionIds) {
                    "Native YouTube required permission scopes must exactly match the built-in manifest."
                }
                require(toolIds.isNotEmpty() && toolIds.all { it in expected.toolIds }) {
                    "Native YouTube tool allowlist is outside the built-in read-only API set."
                }
                require(toolIds.none { it in NativeYouTubePluginDefinition.mutationTools }) {
                    "YouTube mutations remain in Creator's exact-payload approval workflow."
                }
            }
            PluginTransport.NATIVE_OPENAPI -> {
                require(id.startsWith("native.api.") && serverId.startsWith("native-api-")) {
                    "Native OpenAPI identity must come from an owner-imported definition."
                }
                require("api.read" in requiredPermissionIds) {
                    "Native OpenAPI plugins must declare api.read."
                }
                require(requiredPermissionIds.all {
                    it in setOf("api.read", "api.write", "api.personal_data")
                }) { "Native OpenAPI manifest requests an unsupported permission." }
                require(endpointHost.isNotBlank() && toolIds.isNotEmpty()) {
                    "Native OpenAPI host and operation allowlist are required."
                }
            }
            PluginTransport.NATIVE_GOOGLE_DRIVE -> {
                val expected = NativeGoogleDrivePluginDefinition.manifest
                require(
                    id == expected.id &&
                        serverId == expected.serverId &&
                        endpointHost.equals(expected.endpointHost, ignoreCase = true) &&
                        publisher == expected.publisher
                ) { "Native Google Drive identity and API host are fixed by the built-in adapter." }
                require(requiredPermissionIds == expected.requiredPermissionIds) {
                    "Google Drive scope must exactly match the built-in read-only manifest."
                }
                require(toolIds.isNotEmpty() && toolIds.all { it in expected.toolIds }) {
                    "Native Google Drive tool allowlist is outside the built-in read-only API set."
                }
            }
        }
    }
}

data class InstalledPlugin(
    val manifest: PluginManifest,
    val state: PluginLifecycleState,
    val approvedPermissionIds: Set<String>,
    val installedAtEpochMillis: Long,
    val updatedAtEpochMillis: Long,
    val stateMessage: String? = null
)

data class PluginMarketplaceItem(
    val manifest: PluginManifest,
    val installed: InstalledPlugin?,
    val updateAvailable: Boolean,
    val catalogAvailable: Boolean
)

/** Host-observed result of one allowlisted plugin tool invocation. */
data class PluginInvocationReceipt(
    val pluginId: String,
    val serverId: String,
    val toolId: String,
    val content: String,
    val untrusted: Boolean,
    val completedAtEpochMillis: Long
)

fun interface PluginCatalogSource {
    fun discover(): List<PluginManifest>
}

class CompositePluginCatalogSource(
    private val sources: List<PluginCatalogSource>
) : PluginCatalogSource {
    override fun discover(): List<PluginManifest> =
        sources.flatMap { it.discover() }
}

interface PluginRegistryPersistence {
    fun load(): List<InstalledPlugin>
    fun save(records: List<InstalledPlugin>)
}

/** Metadata-only encrypted registry; credentials remain in ApiKeyVault. */
class EncryptedPluginRegistryPersistence(context: Context) : PluginRegistryPersistence {
    private val store = EncryptedRegistryDocumentStore(
        context.applicationContext,
        fileName = "plugin-marketplace.v1.json.enc",
        keyAlias = "deadshot.plugin.marketplace.registry.aes.v1"
    )

    override fun load(): List<InstalledPlugin> {
        val array = store.read()
        return (0 until array.length()).map { decode(array.getJSONObject(it)) }
    }

    override fun save(records: List<InstalledPlugin>) {
        require(records.size <= 128) { "Plugin registry exceeds the supported record count." }
        require(records.map { it.manifest.id }.distinct().size == records.size) {
            "Plugin registry contains duplicate IDs."
        }
        val array = JSONArray()
        records.forEach { array.put(encode(it)) }
        store.write(array)
    }

    private fun encode(record: InstalledPlugin): JSONObject {
        val manifest = record.manifest
        return JSONObject()
            .put("id", manifest.id)
            .put("displayName", manifest.displayName)
            .put("description", manifest.description)
            .put("publisher", manifest.publisher)
            .put("version", manifest.version)
            .put("category", manifest.category)
            .put("transport", manifest.transport.name)
            .put("serverId", manifest.serverId)
            .put("endpointHost", manifest.endpointHost)
            .put("toolIds", JSONArray(manifest.toolIds.sorted()))
            .put("requiredPermissionIds", JSONArray(manifest.requiredPermissionIds.sorted()))
            .put("state", record.state.name)
            .put("approvedPermissionIds", JSONArray(record.approvedPermissionIds.sorted()))
            .put("installedAtEpochMillis", record.installedAtEpochMillis)
            .put("updatedAtEpochMillis", record.updatedAtEpochMillis)
            .put("stateMessage", record.stateMessage)
    }

    private fun decode(json: JSONObject): InstalledPlugin {
        val manifest = PluginManifest(
            id = json.getString("id"),
            displayName = json.getString("displayName"),
            description = json.getString("description"),
            publisher = json.getString("publisher"),
            version = json.getString("version"),
            category = json.getString("category"),
            transport = PluginTransport.valueOf(json.getString("transport")),
            serverId = json.getString("serverId"),
            endpointHost = json.getString("endpointHost"),
            toolIds = readSet(json.getJSONArray("toolIds")),
            requiredPermissionIds = readSet(json.getJSONArray("requiredPermissionIds"))
        )
        manifest.validate()
        return InstalledPlugin(
            manifest = manifest,
            state = PluginLifecycleState.valueOf(json.getString("state")),
            approvedPermissionIds = readSet(json.getJSONArray("approvedPermissionIds")),
            installedAtEpochMillis = json.getLong("installedAtEpochMillis"),
            updatedAtEpochMillis = json.getLong("updatedAtEpochMillis"),
            stateMessage = json.optString("stateMessage").takeIf { it.isNotBlank() && it != "null" }
        )
    }

    private fun readSet(array: JSONArray): Set<String> =
        (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotBlank) }.toSet()
}

interface PluginRuntimeAdapter {
    suspend fun enable(manifest: PluginManifest, approvedPermissionIds: Set<String>)
    suspend fun disable(manifest: PluginManifest)
    suspend fun uninstall(manifest: PluginManifest)

    fun availableTools(manifest: PluginManifest): List<McpAvailableTool> = emptyList()

    fun requiresOwnerApproval(manifest: PluginManifest, toolId: String): Boolean = true

    /** Exact permission subset needed for one declared operation, defaults to the full manifest. */
    fun requiredPermissionIds(
        manifest: PluginManifest,
        toolId: String,
        sensitivity: DataSensitivity = DataSensitivity.PUBLIC
    ): Set<String> = if (toolId in manifest.toolIds) manifest.requiredPermissionIds else emptySet()

    suspend fun invoke(
        manifest: PluginManifest,
        toolId: String,
        arguments: JSONObject,
        ownerApproved: Boolean,
        sensitivity: DataSensitivity
    ): PluginInvocationReceipt {
        throw UnsupportedOperationException("This plugin transport does not expose a tool invocation adapter.")
    }
}

/** Reuses the host's MCP transport, OAuth vault, tool allowlist and risk/approval gateway. */
class McpPluginRuntimeAdapter(
    private val manager: McpServerManager
) : PluginRuntimeAdapter {
    override suspend fun enable(manifest: PluginManifest, approvedPermissionIds: Set<String>) {
        require(manifest.transport == PluginTransport.REMOTE_MCP)
        require(approvedPermissionIds.containsAll(manifest.requiredPermissionIds)) {
            "Owner approval is missing one or more plugin permissions."
        }
        val configuration = manager.configurations().firstOrNull { it.serverId == manifest.serverId }
            ?: error("Configure this MCP connector in Settings before installing the plugin.")
        require(configuration.approvedToolIds.containsAll(manifest.toolIds)) {
            "The plugin requests tools outside the owner's current MCP allowlist."
        }
        if ("mcp.personal_data" in manifest.requiredPermissionIds) {
            require(configuration.allowPersonalData) {
                "Personal-data sharing has not been explicitly approved for this MCP connector."
            }
        }
        val tools = if (configuration.enabled) manager.connect(manifest.serverId)
        else manager.enable(manifest.serverId)
        require(tools.map { it.name }.toSet().containsAll(manifest.toolIds)) {
            "The MCP server did not return every owner-approved tool. Activation was rejected."
        }
    }

    override suspend fun disable(manifest: PluginManifest) {
        manager.disable(manifest.serverId)
    }

    override suspend fun uninstall(manifest: PluginManifest) {
        manager.remove(manifest.serverId)
    }

    override fun requiresOwnerApproval(manifest: PluginManifest, toolId: String): Boolean =
        manifest.transport != PluginTransport.REMOTE_MCP ||
            toolId !in manifest.toolIds ||
            manager.requiresOwnerApproval(manifest.serverId, toolId)

    override suspend fun invoke(
        manifest: PluginManifest,
        toolId: String,
        arguments: JSONObject,
        ownerApproved: Boolean,
        sensitivity: DataSensitivity
    ): PluginInvocationReceipt {
        require(manifest.transport == PluginTransport.REMOTE_MCP)
        require(toolId in manifest.toolIds) { "The requested tool is not declared by this plugin manifest." }
        val result = manager.callTool(
            serverId = manifest.serverId,
            toolName = toolId,
            arguments = arguments,
            ownerApproved = ownerApproved,
            sensitivity = sensitivity
        )
        val serialized = result.content.joinToString("\n") { item ->
            when (item.optString("type")) {
                "text" -> item.optString("text")
                "image", "audio", "resource" ->
                    "[" + item.optString("type") + " content returned; binary/reference data is not expanded]"
                else -> item.toString()
            }
        }
        McpRuntimeMemoryBudget.requireCharacters(serialized.length.toLong(), "Plugin tool result")
        return PluginInvocationReceipt(
            pluginId = manifest.id,
            serverId = result.serverId,
            toolId = result.toolName,
            content = serialized,
            untrusted = true,
            completedAtEpochMillis = System.currentTimeMillis()
        )
    }
}

/** Discovers marketplace entries from the owner's configured MCP connector registry. */
class McpPluginCatalogSource(
    private val manager: McpServerManager
) : PluginCatalogSource {
    override fun discover(): List<PluginManifest> = manager.configurations()
        .filter { it.approvedToolIds.isNotEmpty() }
        .map { configuration ->
        val host = requireNotNull(URI(configuration.endpoint).host) { "MCP endpoint has no hostname." }
        val suffix = MessageDigest.getInstance("SHA-256")
            .digest(configuration.serverId.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(10)
        val normalizedId = configuration.serverId.lowercase()
            .replace(Regex("[^a-z0-9._-]"), "_")
            .take(80)
        PluginManifest(
            id = "mcp.$normalizedId.$suffix",
            displayName = configuration.serverId,
            description = "Owner-configured MCP connector at $host with ${configuration.approvedToolIds.size} allowlisted tools.",
            publisher = host,
            version = "1.0.0",
            category = "connectors",
            transport = PluginTransport.REMOTE_MCP,
            serverId = configuration.serverId,
            endpointHost = host,
            toolIds = configuration.approvedToolIds,
            requiredPermissionIds = buildSet {
                add("mcp.execute")
                if (configuration.allowPersonalData) add("mcp.personal_data")
            }
        ).also { it.validate() }
    }
}

/** Dispatches built-in native API and MCP adapters without loading marketplace code. */
class CompositePluginRuntimeAdapter(
    private val adapters: Map<PluginTransport, PluginRuntimeAdapter>
) : PluginRuntimeAdapter {
    private fun adapter(manifest: PluginManifest): PluginRuntimeAdapter =
        requireNotNull(adapters[manifest.transport]) {
            "No built-in runtime adapter is registered for ${manifest.transport}."
        }

    override suspend fun enable(manifest: PluginManifest, approvedPermissionIds: Set<String>) =
        adapter(manifest).enable(manifest, approvedPermissionIds)

    override suspend fun disable(manifest: PluginManifest) =
        adapter(manifest).disable(manifest)

    override suspend fun uninstall(manifest: PluginManifest) =
        adapter(manifest).uninstall(manifest)

    override fun availableTools(manifest: PluginManifest): List<McpAvailableTool> =
        adapter(manifest).availableTools(manifest)

    override fun requiresOwnerApproval(manifest: PluginManifest, toolId: String): Boolean =
        adapter(manifest).requiresOwnerApproval(manifest, toolId)

    override fun requiredPermissionIds(
        manifest: PluginManifest,
        toolId: String,
        sensitivity: DataSensitivity
    ): Set<String> = adapter(manifest).requiredPermissionIds(manifest, toolId, sensitivity)

    override suspend fun invoke(
        manifest: PluginManifest,
        toolId: String,
        arguments: JSONObject,
        ownerApproved: Boolean,
        sensitivity: DataSensitivity
    ): PluginInvocationReceipt =
        adapter(manifest).invoke(manifest, toolId, arguments, ownerApproved, sensitivity)
}

/** Encrypted lifecycle registry. Runtime-enabled entries are safely disabled after restart. */
class PluginMarketplaceRegistry(
    private val persistence: PluginRegistryPersistence
) {
    private val records = LinkedHashMap<String, InstalledPlugin>()
    @Volatile private var unavailableReason: String? = null

    init {
        try {
            persistence.load().forEach { saved ->
                saved.manifest.validate()
                require(saved.manifest.id !in records) { "Duplicate persisted plugin ID." }
                records[saved.manifest.id] = if (saved.state == PluginLifecycleState.ENABLED) {
                    saved.copy(
                        state = PluginLifecycleState.DISABLED,
                        updatedAtEpochMillis = System.currentTimeMillis(),
                        stateMessage = "App restarted; runtime connections are not restored automatically. Enable explicitly."
                    )
                } else saved
            }
            // Persist the safe post-restart DISABLED state. If the encrypted store cannot
            // be read or written, fail closed and never silently replace/corrupt the registry.
            persistLocked()
        } catch (failure: Exception) {
            records.clear()
            unavailableReason =
                "Encrypted plugin registry is unavailable. No stored entries were reset. " +
                (failure.message ?: failure.javaClass.simpleName).take(180)
        }
    }

    @Synchronized
    fun availabilityError(): String? = unavailableReason

    private fun ensureAvailable() {
        unavailableReason?.let { throw IllegalStateException(it) }
    }

    @Synchronized
    fun all(): List<InstalledPlugin> {
        ensureAvailable()
        return records.values.toList()
    }

    @Synchronized
    fun find(pluginId: String): InstalledPlugin? {
        ensureAvailable()
        return records[pluginId]
    }

    @Synchronized
    fun install(
        manifest: PluginManifest,
        approvedPermissions: Set<String>,
        now: Long = System.currentTimeMillis()
    ): InstalledPlugin {
        ensureAvailable()
        manifest.validate()
        require(manifest.id !in records) { "Plugin is already installed." }
        require(approvedPermissions.containsAll(manifest.requiredPermissionIds) &&
            approvedPermissions.all { it in manifest.requiredPermissionIds }) {
            "Explicit owner approval must match the plugin's declared permission set."
        }
        val record = InstalledPlugin(
            manifest = manifest,
            state = PluginLifecycleState.INSTALLED,
            approvedPermissionIds = approvedPermissions,
            installedAtEpochMillis = now,
            updatedAtEpochMillis = now,
            stateMessage = "Installed. Runtime access remains disabled until the owner enables it."
        )
        val candidate = LinkedHashMap(records).apply { put(manifest.id, record) }
        persistence.save(candidate.values.toList())
        records.clear()
        records.putAll(candidate)
        return record
    }

    @Synchronized
    fun update(record: InstalledPlugin): InstalledPlugin {
        ensureAvailable()
        record.manifest.validate()
        require(record.manifest.id in records) { "Plugin is not installed." }
        require(record.approvedPermissionIds.all { it in record.manifest.requiredPermissionIds }) {
            "Saved plugin approval contains a permission not declared by its manifest."
        }
        if (record.state == PluginLifecycleState.ENABLED) {
            require(record.approvedPermissionIds.containsAll(record.manifest.requiredPermissionIds)) {
                "An enabled plugin must have explicit approval for every required permission."
            }
        }
        val updated = record.copy(updatedAtEpochMillis = System.currentTimeMillis())
        val candidate = LinkedHashMap(records).apply { put(record.manifest.id, updated) }
        persistence.save(candidate.values.toList())
        records.clear()
        records.putAll(candidate)
        return updated
    }

    @Synchronized
    fun remove(pluginId: String): Boolean {
        ensureAvailable()
        if (pluginId !in records) return false
        val candidate = LinkedHashMap(records).apply { remove(pluginId) }
        persistence.save(candidate.values.toList())
        records.clear()
        records.putAll(candidate)
        return true
    }

    private fun persistLocked() = persistence.save(records.values.toList())
}

/**
 * Search combines live connector discovery with installed records. Install, enable,
 * update and uninstall are separate owner actions; updates never widen scopes silently.
 */
class PluginMarketplaceManager(
    private val registry: PluginMarketplaceRegistry,
    private val catalogSource: PluginCatalogSource,
    private val runtime: PluginRuntimeAdapter
) {
    private val lifecycleMutex = Mutex()
    @Volatile private var catalog: Map<String, PluginManifest> = emptyMap()

    fun refreshCatalog(): List<PluginMarketplaceItem> {
        val discovered = catalogSource.discover()
        require(discovered.map { it.id }.distinct().size == discovered.size) {
            "The plugin catalog returned duplicate IDs."
        }
        discovered.forEach { it.validate() }
        catalog = discovered.associateBy { it.id }
        return search("")
    }

    fun registryAvailabilityError(): String? = registry.availabilityError()

    /** Only enabled plugin runtimes expose tools to the agent planner. */
    fun availableTools(): List<McpAvailableTool> =
        registry.all()
            .filter { it.state == PluginLifecycleState.ENABLED }
            .flatMap { record ->
                runtime.availableTools(record.manifest).filter { tool ->
                    tool.serverId == record.manifest.serverId &&
                        tool.name in record.manifest.toolIds
                }
            }
            .distinctBy { it.serverId to it.name }

    /** Returns the installed plugin that owns a server/tool pair, including disabled entries. */
    fun installedPluginForTool(serverId: String, toolId: String): InstalledPlugin? {
        val matches = registry.all().filter {
            it.manifest.serverId == serverId && toolId in it.manifest.toolIds
        }
        require(matches.size <= 1) { "Multiple installed plugins claim the same MCP server/tool pair." }
        return matches.singleOrNull()
    }

    /**
     * Per-operation grants keep an agent's read-only use of an OpenAPI connector
     * separate from its mutating operations. The result can never expand the
     * owner-approved plugin manifest permission ceiling.
     */
    fun requiredPermissionIdsForTool(
        pluginId: String,
        toolId: String,
        sensitivity: DataSensitivity = DataSensitivity.PUBLIC
    ): Set<String> {
        val current = runCatching { registry.find(pluginId) }.getOrNull() ?: return emptySet()
        if (current.state != PluginLifecycleState.ENABLED ||
            toolId !in current.manifest.toolIds ||
            !current.approvedPermissionIds.containsAll(current.manifest.requiredPermissionIds)
        ) return emptySet()
        val required = runtime.requiredPermissionIds(current.manifest, toolId, sensitivity)
        require(required.isNotEmpty() && current.manifest.requiredPermissionIds.containsAll(required)) {
            "Runtime permission mapping is empty or exceeds the owner-approved manifest."
        }
        return required
    }

    /** Fail closed when lifecycle, manifest scope or live transport approval is uncertain. */
    fun requiresOwnerApproval(pluginId: String, toolId: String): Boolean {
        val current = runCatching { registry.find(pluginId) }.getOrNull() ?: return true
        if (current.state != PluginLifecycleState.ENABLED) return true
        if (!current.approvedPermissionIds.containsAll(current.manifest.requiredPermissionIds) ||
            toolId !in current.manifest.toolIds
        ) {
            return true
        }
        return runtime.requiresOwnerApproval(current.manifest, toolId)
    }

    fun search(query: String): List<PluginMarketplaceItem> {
        val installed = registry.all().associateBy { it.manifest.id }
        val manifests = LinkedHashMap<String, PluginManifest>()
        catalog.forEach { (id, manifest) -> manifests[id] = manifest }
        installed.forEach { (id, record) -> if (id !in manifests) manifests[id] = record.manifest }
        val normalized = query.trim().lowercase()
        return manifests.values.asSequence()
            .filter { manifest ->
                normalized.isBlank() || listOf(
                    manifest.id, manifest.displayName, manifest.description,
                    manifest.publisher, manifest.category, manifest.serverId, manifest.endpointHost
                ).any { normalized in it.lowercase() } ||
                    manifest.toolIds.any { normalized in it.lowercase() }
            }
            .map { manifest ->
                val record = installed[manifest.id]
                PluginMarketplaceItem(
                    manifest = manifest,
                    installed = record,
                    updateAvailable = record != null && record.manifest != manifest,
                    catalogAvailable = manifest.id in catalog
                )
            }
            .sortedBy { it.manifest.displayName.lowercase() }
            .toList()
    }

    suspend fun install(pluginId: String, approvedPermissions: Set<String>): InstalledPlugin =
        lifecycleMutex.withLock {
            val manifest = requireNotNull(catalog[pluginId]) { "Plugin is not in the current catalog." }
            registry.install(manifest, approvedPermissions)
        }

    /**
     * Runtime activation and encrypted lifecycle persistence form one fail-closed
     * transition. If the runtime starts but the ENABLED state cannot be committed,
     * detach it again before returning; the agent planner never sees a half-enabled entry.
     */
    suspend fun enable(pluginId: String): InstalledPlugin = lifecycleMutex.withLock {
        val current = requireNotNull(registry.find(pluginId)) { "Plugin is not installed." }
        check(current.state != PluginLifecycleState.NEEDS_OWNER_REVIEW) {
            "Review and apply the plugin update before enabling it."
        }
        check(current.state != PluginLifecycleState.ENABLED) { "Plugin is already enabled." }
        val latest = requireNotNull(catalog[pluginId]) { "Plugin source is no longer available." }
        check(latest == current.manifest) { "A plugin update is available. Apply it with owner review first." }
        require(current.approvedPermissionIds.containsAll(current.manifest.requiredPermissionIds)) {
            "Saved owner permissions do not cover the current plugin manifest."
        }
        try {
            runtime.enable(current.manifest, current.approvedPermissionIds)
            registry.update(current.copy(
                state = PluginLifecycleState.ENABLED,
                stateMessage = "Enabled. Tool access is limited to the saved owner-approved transport, manifest and permission scopes."
            ))
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                val cleanup = runCatching { runtime.disable(current.manifest) }.exceptionOrNull()
                val message = if (cleanup == null) {
                    "Activation was cancelled; runtime detachment was attempted and the plugin remains unavailable."
                } else {
                    "Activation was cancelled and runtime detachment needs review: " +
                        (cleanup.message ?: cleanup.javaClass.simpleName).take(220)
                }
                runCatching {
                    registry.update(current.copy(state = PluginLifecycleState.FAILED, stateMessage = message))
                }
            }
            throw cancelled
        } catch (failure: Exception) {
            val cleanup = withContext(NonCancellable) {
                runCatching { runtime.disable(current.manifest) }.exceptionOrNull()
            }
            val message = buildString {
                append("Activation failed closed: ")
                append((failure.message ?: failure.javaClass.simpleName).take(220))
                if (cleanup != null) {
                    append(". Runtime detachment needs review: ")
                    append((cleanup.message ?: cleanup.javaClass.simpleName).take(180))
                } else {
                    append(". Runtime detachment was attempted.")
                }
            }
            withContext(NonCancellable) {
                runCatching {
                    registry.update(current.copy(state = PluginLifecycleState.FAILED, stateMessage = message))
                }
            }
            throw failure
        }
    }

    /**
     * Persist DISABLED before touching the transport. If disconnect fails, the local
     * registry still stops exposing this plugin to agents and rejects new invocations.
     */
    suspend fun disable(pluginId: String): InstalledPlugin = lifecycleMutex.withLock {
        val current = requireNotNull(registry.find(pluginId)) { "Plugin is not installed." }
        val detachRuntime = current.state == PluginLifecycleState.ENABLED ||
            current.state == PluginLifecycleState.FAILED ||
            current.stateMessage.orEmpty().contains("detachment failed", ignoreCase = true) ||
            current.stateMessage.orEmpty().contains("detachment was interrupted", ignoreCase = true)
        val disabled = registry.update(current.copy(
            state = PluginLifecycleState.DISABLED,
            stateMessage = "Disabled by owner. Runtime detachment is being reconciled."
        ))
        if (!detachRuntime) return@withLock registry.update(disabled.copy(
            stateMessage = "Disabled by owner. Runtime connection is detached."
        ))

        try {
            runtime.disable(current.manifest)
            registry.update(disabled.copy(stateMessage = "Disabled by owner. Runtime connection is detached."))
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                runCatching {
                    registry.update(disabled.copy(
                        stateMessage = "Plugin remains disabled. Runtime detachment was interrupted; review connector state before reconnecting."
                    ))
                }
            }
            throw cancelled
        } catch (failure: Exception) {
            withContext(NonCancellable) {
                runCatching {
                    registry.update(disabled.copy(
                        stateMessage = "Plugin remains disabled, but transport detachment failed and needs review: " +
                            (failure.message ?: failure.javaClass.simpleName).take(220)
                    ))
                }
            }
            throw failure
        }
    }

    /**
     * Updates are committed as DISABLED before transport cleanup. The owner must
     * explicitly re-enable the reviewed manifest after the old runtime is detached.
     */
    suspend fun update(pluginId: String, approvedPermissions: Set<String>): InstalledPlugin =
        lifecycleMutex.withLock {
            val current = requireNotNull(registry.find(pluginId)) { "Plugin is not installed." }
            val latest = requireNotNull(catalog[pluginId]) { "Latest plugin manifest is unavailable." }
            require(latest.publisher == current.manifest.publisher &&
                latest.transport == current.manifest.transport &&
                latest.serverId == current.manifest.serverId) {
                "Plugin publisher or runtime identity changed. Replacement is blocked."
            }
            require(approvedPermissions.containsAll(latest.requiredPermissionIds) &&
                approvedPermissions.all { it in latest.requiredPermissionIds }) {
                "Re-approve the complete current plugin permission set before updating."
            }

            val needsDetach = current.state == PluginLifecycleState.ENABLED ||
                current.state == PluginLifecycleState.FAILED ||
                current.stateMessage.orEmpty().contains("detachment failed", ignoreCase = true) ||
                current.stateMessage.orEmpty().contains("detachment was interrupted", ignoreCase = true)
            val updated = registry.update(current.copy(
                manifest = latest,
                state = PluginLifecycleState.DISABLED,
                approvedPermissionIds = approvedPermissions,
                stateMessage = "Updated after owner review. Runtime detachment is being reconciled; enable explicitly afterward."
            ))
            if (!needsDetach) return@withLock registry.update(updated.copy(
                stateMessage = "Updated after owner review. Enable explicitly to connect the runtime."
            ))
            try {
                runtime.disable(current.manifest)
                registry.update(updated.copy(
                    stateMessage = "Updated after owner review. Runtime detached; enable explicitly to connect the new manifest."
                ))
            } catch (cancelled: CancellationException) {
                withContext(NonCancellable) {
                    runCatching {
                        registry.update(updated.copy(
                            stateMessage = "Updated and disabled. Runtime detachment was interrupted; review connector state before enabling."
                        ))
                    }
                }
                throw cancelled
            } catch (failure: Exception) {
                withContext(NonCancellable) {
                    runCatching {
                        registry.update(updated.copy(
                            stateMessage = "Updated and disabled, but old runtime detachment failed and needs review: " +
                                (failure.message ?: failure.javaClass.simpleName).take(220)
                        ))
                    }
                }
                throw failure
            }
        }

    /**
     * Invokes only a tool declared by an installed, enabled plugin whose exact
     * permission set was approved. The lifecycle mutex prevents disable/update/
     * uninstall from racing an in-flight invocation. MCP execution still passes
     * through the central schema, data-sensitivity, risk and audit gateway.
     */
    suspend fun invoke(
        pluginId: String,
        toolId: String,
        arguments: JSONObject,
        ownerApproved: Boolean,
        sensitivity: DataSensitivity
    ): PluginInvocationReceipt = lifecycleMutex.withLock {
        val current = requireNotNull(registry.find(pluginId)) { "Plugin is not installed." }
        check(current.state == PluginLifecycleState.ENABLED) {
            "Plugin must be explicitly enabled before its tools can execute."
        }
        check(current.approvedPermissionIds.containsAll(current.manifest.requiredPermissionIds)) {
            "The complete plugin permission scope was not approved by the owner."
        }
        require(toolId in current.manifest.toolIds) {
            "The requested tool is outside this plugin's declared tool allowlist."
        }
        require(arguments.toString().length in 2..MAX_PLUGIN_ARGUMENT_CHARS) {
            "Plugin tool arguments exceed the supported request limit."
        }
        val operationPermissions = runtime.requiredPermissionIds(
            manifest = current.manifest,
            toolId = toolId,
            sensitivity = sensitivity
        )
        require(operationPermissions.isNotEmpty()) {
            "The plugin runtime did not authorize a permission set for this operation."
        }
        check(current.approvedPermissionIds.containsAll(operationPermissions)) {
            "The selected operation requires permissions that were not approved during plugin installation."
        }
        if (sensitivity == DataSensitivity.PERSONAL) {
            val personalDataPermission = when (current.manifest.transport) {
                PluginTransport.REMOTE_MCP -> "mcp.personal_data"
                PluginTransport.NATIVE_GITHUB -> "github.private_repositories"
                PluginTransport.NATIVE_YOUTUBE -> "youtube.account.read"
                PluginTransport.NATIVE_GOOGLE_DRIVE -> "google.drive.read"
                PluginTransport.NATIVE_OPENAPI -> "api.personal_data"
            }
            check(personalDataPermission in current.approvedPermissionIds) {
                "This plugin was not approved to receive personal/private account data."
            }
        }
        if (sensitivity == DataSensitivity.CONFIDENTIAL) {
            throw SecurityException("Confidential data is blocked from external plugin transports.")
        }
        val approvalRequired = runtime.requiresOwnerApproval(current.manifest, toolId)
        check(!approvalRequired || ownerApproved) {
            "This plugin tool requires explicit owner approval of the exact action."
        }
        runtime.invoke(
            manifest = current.manifest,
            toolId = toolId,
            arguments = arguments,
            ownerApproved = ownerApproved,
            sensitivity = sensitivity
        )
    }

    /**
     * Uninstall removes agent access before transport cleanup. If remote cleanup fails,
     * the disabled registry entry remains visible for retry instead of becoming callable.
     */
    suspend fun uninstall(pluginId: String) = lifecycleMutex.withLock {
        val current = requireNotNull(registry.find(pluginId)) { "Plugin is not installed." }
        val needsDetach = current.state == PluginLifecycleState.ENABLED ||
            current.state == PluginLifecycleState.FAILED ||
            current.stateMessage.orEmpty().contains("detachment failed", ignoreCase = true) ||
            current.stateMessage.orEmpty().contains("detachment was interrupted", ignoreCase = true)
        val disabled = registry.update(current.copy(
            state = PluginLifecycleState.DISABLED,
            stateMessage = "Uninstall requested. Runtime access is disabled while cleanup runs."
        ))
        try {
            if (needsDetach) runtime.disable(current.manifest)
            runtime.uninstall(current.manifest)
            registry.remove(pluginId)
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                runCatching {
                    registry.update(disabled.copy(
                        stateMessage = "Plugin remains disabled. Uninstall cleanup was interrupted; review connector state before retrying."
                    ))
                }
            }
            throw cancelled
        } catch (failure: Exception) {
            withContext(NonCancellable) {
                runCatching {
                    registry.update(disabled.copy(
                        stateMessage = "Plugin remains disabled, but uninstall cleanup failed: " +
                            (failure.message ?: failure.javaClass.simpleName).take(220)
                    ))
                }
            }
            throw failure
        }
    }

    private companion object {
        const val MAX_PLUGIN_ARGUMENT_CHARS = 32 * 1024
    }
}
