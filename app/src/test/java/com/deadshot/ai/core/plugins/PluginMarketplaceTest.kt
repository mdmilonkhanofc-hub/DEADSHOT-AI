package com.deadshot.ai.core.plugins

import com.deadshot.ai.core.brain.DataSensitivity
import com.deadshot.ai.core.mcp.McpAvailableTool
import com.deadshot.ai.core.mcp.McpToolRisk
import org.json.JSONObject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginMarketplaceTest {
    @Test
    fun installRequiresExactExplicitPermissionApproval() {
        val registry = PluginMarketplaceRegistry(MemoryPersistence())
        val manifest = manifest()
        var rejected = false
        try {
            registry.install(manifest, emptySet(), now = 100L)
        } catch (_: IllegalArgumentException) {
            rejected = true
        }
        assertTrue(rejected)

        val installed = registry.install(manifest, manifest.requiredPermissionIds, now = 100L)
        assertEquals(PluginLifecycleState.INSTALLED, installed.state)
        assertEquals(100L, installed.installedAtEpochMillis)
    }

    @Test
    fun lifecycleUsesHostRuntimeAndUninstallRemovesRegistryEntry() = runBlocking {
        val persistence = MemoryPersistence()
        val registry = PluginMarketplaceRegistry(persistence)
        val catalog = MutableCatalog(listOf(manifest()))
        val runtime = FakeRuntime()
        val manager = PluginMarketplaceManager(registry, catalog, runtime)

        val listed = manager.refreshCatalog()
        assertEquals(1, listed.size)
        val installed = manager.install("mcp.test-server.1234567890", setOf("mcp.execute"))
        assertEquals(PluginLifecycleState.INSTALLED, installed.state)

        val enabled = manager.enable(installed.manifest.id)
        assertEquals(PluginLifecycleState.ENABLED, enabled.state)
        assertEquals(listOf("enable"), runtime.events)

        val disabled = manager.disable(installed.manifest.id)
        assertEquals(PluginLifecycleState.DISABLED, disabled.state)
        assertEquals(listOf("enable", "disable"), runtime.events)

        manager.uninstall(installed.manifest.id)
        assertNull(registry.find(installed.manifest.id))
        assertEquals(listOf("enable", "disable", "uninstall"), runtime.events)
    }

    @Test
    fun installedPluginToolLookupAndApprovalGateRespectLifecycleState() = runBlocking {
        val manifest = manifest()
        val registry = PluginMarketplaceRegistry(MemoryPersistence())
        val runtime = FakeRuntime()
        val manager = PluginMarketplaceManager(
            registry,
            MutableCatalog(listOf(manifest)),
            runtime
        )
        manager.refreshCatalog()
        manager.install(manifest.id, setOf("mcp.execute"))

        val installed = manager.installedPluginForTool(manifest.serverId, "calendar.read")
        assertNotNull(installed)
        assertEquals(manifest.id, installed?.manifest?.id)
        assertNull(manager.installedPluginForTool("another-server", "calendar.read"))
        assertTrue(manager.requiresOwnerApproval(manifest.id, "calendar.read"))

        manager.enable(manifest.id)
        assertFalse(manager.requiresOwnerApproval(manifest.id, "calendar.read"))
        assertTrue(manager.requiresOwnerApproval(manifest.id, "calendar.delete"))

        manager.disable(manifest.id)
        assertTrue(manager.requiresOwnerApproval(manifest.id, "calendar.read"))
    }

    @Test
    fun toolInvocationRequiresEnabledPluginDeclaredToolAndApprovedDataScope() = runBlocking {
        val registry = PluginMarketplaceRegistry(MemoryPersistence())
        val manifest = manifest()
        val runtime = FakeRuntime()
        val manager = PluginMarketplaceManager(
            registry,
            MutableCatalog(listOf(manifest)),
            runtime
        )
        manager.refreshCatalog()
        manager.install(manifest.id, setOf("mcp.execute"))

        var disabledRejected = false
        try {
            manager.invoke(
                pluginId = manifest.id,
                toolId = "calendar.read",
                arguments = JSONObject().put("limit", 3),
                ownerApproved = false,
                sensitivity = DataSensitivity.PUBLIC
            )
        } catch (_: IllegalStateException) {
            disabledRejected = true
        }
        assertTrue(disabledRejected)

        manager.enable(manifest.id)
        var personalDataRejected = false
        try {
            manager.invoke(
                pluginId = manifest.id,
                toolId = "calendar.read",
                arguments = JSONObject().put("limit", 3),
                ownerApproved = false,
                sensitivity = DataSensitivity.PERSONAL
            )
        } catch (_: IllegalStateException) {
            personalDataRejected = true
        }
        assertTrue(personalDataRejected)

        var undeclaredToolRejected = false
        try {
            manager.invoke(
                pluginId = manifest.id,
                toolId = "calendar.delete",
                arguments = JSONObject(),
                ownerApproved = false,
                sensitivity = DataSensitivity.PUBLIC
            )
        } catch (_: IllegalArgumentException) {
            undeclaredToolRejected = true
        }
        assertTrue(undeclaredToolRejected)

        val receipt = manager.invoke(
            pluginId = manifest.id,
            toolId = "calendar.read",
            arguments = JSONObject().put("limit", 3),
            ownerApproved = false,
            sensitivity = DataSensitivity.PUBLIC
        )
        assertEquals(manifest.id, receipt.pluginId)
        assertEquals("calendar.read", receipt.toolId)
        assertEquals("fake remote content", receipt.content)
        assertTrue(receipt.untrusted)
        assertEquals(false, runtime.lastOwnerApproved)
        assertEquals(listOf("enable", "invoke:calendar.read"), runtime.events)

        manager.disable(manifest.id)
        var disabledAfterRevokeRejected = false
        try {
            manager.invoke(
                pluginId = manifest.id,
                toolId = "calendar.read",
                arguments = JSONObject(),
                ownerApproved = false,
                sensitivity = DataSensitivity.PUBLIC
            )
        } catch (_: IllegalStateException) {
            disabledAfterRevokeRejected = true
        }
        assertTrue(disabledAfterRevokeRejected)
    }

    @Test
    fun runtimeActivationIsRolledBackWhenEnabledStateCannotBePersisted() = runBlocking {
        val persistence = MemoryPersistence()
        val registry = PluginMarketplaceRegistry(persistence)
        val manifest = manifest()
        val runtime = FakeRuntime()
        val manager = PluginMarketplaceManager(registry, MutableCatalog(listOf(manifest)), runtime)
        manager.refreshCatalog()
        manager.install(manifest.id, manifest.requiredPermissionIds)

        persistence.failWrites = true
        var rejected = false
        try {
            manager.enable(manifest.id)
        } catch (_: IllegalStateException) {
            rejected = true
        }

        assertTrue(rejected)
        assertTrue("Persistence failure must trigger runtime detachment.", runtime.events.contains("disable"))
        assertTrue(manager.availableTools().isEmpty())
        assertEquals(PluginLifecycleState.INSTALLED, registry.find(manifest.id)?.state)
    }

    @Test
    fun failedTransportDisableStillRemovesPluginFromAgentDiscovery() = runBlocking {
        val manifest = manifest()
        val registry = PluginMarketplaceRegistry(MemoryPersistence())
        val runtime = FakeRuntime()
        val manager = PluginMarketplaceManager(registry, MutableCatalog(listOf(manifest)), runtime)
        manager.refreshCatalog()
        manager.install(manifest.id, manifest.requiredPermissionIds)
        manager.enable(manifest.id)
        assertEquals(1, manager.availableTools().size)

        runtime.failDisable = true
        var failed = false
        try {
            manager.disable(manifest.id)
        } catch (_: IllegalStateException) {
            failed = true
        }

        assertTrue(failed)
        assertEquals(PluginLifecycleState.DISABLED, registry.find(manifest.id)?.state)
        assertTrue(manager.availableTools().isEmpty())
        assertTrue(manager.requiresOwnerApproval(manifest.id, "calendar.read"))
        assertTrue(registry.find(manifest.id)?.stateMessage.orEmpty().contains("remains disabled"))
    }

    @Test
    fun failedUninstallLeavesDisabledRecordAndNeverRestoresAgentToolAccess() = runBlocking {
        val manifest = manifest()
        val registry = PluginMarketplaceRegistry(MemoryPersistence())
        val runtime = FakeRuntime()
        val manager = PluginMarketplaceManager(registry, MutableCatalog(listOf(manifest)), runtime)
        manager.refreshCatalog()
        manager.install(manifest.id, manifest.requiredPermissionIds)
        manager.enable(manifest.id)

        runtime.failUninstall = true
        var failed = false
        try {
            manager.uninstall(manifest.id)
        } catch (_: IllegalStateException) {
            failed = true
        }

        assertTrue(failed)
        assertEquals(PluginLifecycleState.DISABLED, registry.find(manifest.id)?.state)
        assertTrue(manager.availableTools().isEmpty())
        assertTrue(registry.find(manifest.id)?.stateMessage.orEmpty().contains("uninstall cleanup failed"))
    }

    @Test
    fun searchIndexesServerPublisherAndToolNames() {
        val registry = PluginMarketplaceRegistry(MemoryPersistence())
        val catalog = MutableCatalog(listOf(manifest()))
        val manager = PluginMarketplaceManager(registry, catalog, FakeRuntime())

        manager.refreshCatalog()
        assertEquals(1, manager.search("calendar.read").size)
        assertEquals(1, manager.search("example.test").size)
        assertTrue(manager.search("not-a-real-tool").isEmpty())
    }

    @Test
    fun permissionExpansionRequiresOwnerReviewAndDoesNotAutoEnable() = runBlocking {
        val registry = PluginMarketplaceRegistry(MemoryPersistence())
        val original = manifest()
        val catalog = MutableCatalog(listOf(original))
        val runtime = FakeRuntime()
        val manager = PluginMarketplaceManager(registry, catalog, runtime)
        manager.refreshCatalog()
        val installed = manager.install(original.id, original.requiredPermissionIds)
        manager.enable(original.id)

        val expanded = original.copy(
            toolIds = original.toolIds + "calendar.write",
            requiredPermissionIds = setOf("mcp.execute", "mcp.personal_data")
        )
        catalog.manifests = listOf(expanded)
        val updateAvailable = manager.refreshCatalog().single()
        assertTrue(updateAvailable.updateAvailable)

        var rejected = false
        try {
            manager.update(original.id, setOf("mcp.execute"))
        } catch (_: IllegalArgumentException) {
            rejected = true
        }
        assertTrue(rejected)
        assertEquals(PluginLifecycleState.ENABLED, registry.find(original.id)?.state)

        val updated = manager.update(original.id, expanded.requiredPermissionIds)
        assertEquals(PluginLifecycleState.DISABLED, updated.state)
        assertEquals(expanded.toolIds, updated.manifest.toolIds)
        assertEquals(listOf("enable", "disable"), runtime.events)
        assertNotNull(installed)
    }

    @Test
    fun runtimeEnabledStateIsNotRestoredAfterProcessRestart() {
        val persistence = MemoryPersistence()
        val manifest = manifest()
        persistence.rows = listOf(
            InstalledPlugin(
                manifest = manifest,
                state = PluginLifecycleState.ENABLED,
                approvedPermissionIds = manifest.requiredPermissionIds,
                installedAtEpochMillis = 10L,
                updatedAtEpochMillis = 20L
            )
        )

        val restored = PluginMarketplaceRegistry(persistence).find(manifest.id)
        assertNotNull(restored)
        assertEquals(PluginLifecycleState.DISABLED, restored?.state)
        assertTrue(restored?.stateMessage.orEmpty().contains("restarted"))
    }

    @Test
    fun encryptedRegistryReadFailureDoesNotResetOrOverwriteStoredData() {
        var saveCalls = 0
        val brokenPersistence = object : PluginRegistryPersistence {
            override fun load(): List<InstalledPlugin> {
                throw IllegalStateException("Android Keystore key is unavailable.")
            }

            override fun save(records: List<InstalledPlugin>) {
                saveCalls += 1
            }
        }

        val registry = PluginMarketplaceRegistry(brokenPersistence)
        assertTrue(registry.availabilityError().orEmpty().contains("No stored entries were reset"))
        assertEquals(0, saveCalls)

        var blocked = false
        try {
            registry.all()
        } catch (_: IllegalStateException) {
            blocked = true
        }
        assertTrue(blocked)
        assertEquals(0, saveCalls)
    }

    @Test
    fun invalidManifestCannotRequestUnknownOrWeaklyNamedPermissions() {
        val invalid = manifest().copy(requiredPermissionIds = setOf("mcp.execute", "android.permission.*"))
        var rejected = false
        try {
            invalid.validate()
        } catch (_: IllegalArgumentException) {
            rejected = true
        }
        assertTrue(rejected)
        assertFalse(manifest().toolIds.isEmpty())
    }

    private fun manifest() = PluginManifest(
        id = "mcp.test-server.1234567890",
        displayName = "Test server",
        description = "Owner-configured test connector.",
        publisher = "example.test",
        version = "1.0.0",
        category = "connectors",
        transport = PluginTransport.REMOTE_MCP,
        serverId = "test-server",
        endpointHost = "example.test",
        toolIds = setOf("calendar.read"),
        requiredPermissionIds = setOf("mcp.execute")
    )

    private class MemoryPersistence(
        var rows: List<InstalledPlugin> = emptyList(),
        var failWrites: Boolean = false
    ) : PluginRegistryPersistence {
        override fun load(): List<InstalledPlugin> = rows.toList()
        override fun save(records: List<InstalledPlugin>) {
            check(!failWrites) { "Encrypted plugin registry persistence failed." }
            rows = records.toList()
        }
    }

    private class MutableCatalog(
        var manifests: List<PluginManifest>
    ) : PluginCatalogSource {
        override fun discover(): List<PluginManifest> = manifests
    }

    private class FakeRuntime : PluginRuntimeAdapter {
        val events = mutableListOf<String>()
        var lastOwnerApproved: Boolean? = null
        var failDisable: Boolean = false
        var failUninstall: Boolean = false

        override fun availableTools(manifest: PluginManifest): List<McpAvailableTool> =
            manifest.toolIds.map { toolId ->
                McpAvailableTool(
                    serverId = manifest.serverId,
                    name = toolId,
                    description = "Fake test tool.",
                    risk = McpToolRisk.READ_ONLY,
                    inputSchema = JSONObject()
                        .put("type", "object")
                        .put("properties", JSONObject())
                        .put("additionalProperties", false)
                )
            }

        override fun requiresOwnerApproval(manifest: PluginManifest, toolId: String): Boolean =
            toolId !in manifest.toolIds

        override suspend fun enable(manifest: PluginManifest, approvedPermissionIds: Set<String>) {
            events += "enable"
        }
        override suspend fun disable(manifest: PluginManifest) {
            events += "disable"
            check(!failDisable) { "Runtime detach failed." }
        }
        override suspend fun uninstall(manifest: PluginManifest) {
            events += "uninstall"
            check(!failUninstall) { "Runtime uninstall failed." }
        }
        override suspend fun invoke(
            manifest: PluginManifest,
            toolId: String,
            arguments: JSONObject,
            ownerApproved: Boolean,
            sensitivity: DataSensitivity
        ): PluginInvocationReceipt {
            events += "invoke:$toolId"
            lastOwnerApproved = ownerApproved
            return PluginInvocationReceipt(
                pluginId = manifest.id,
                serverId = manifest.serverId,
                toolId = toolId,
                content = "fake remote content",
                untrusted = true,
                completedAtEpochMillis = 200L
            )
        }
    }
}
