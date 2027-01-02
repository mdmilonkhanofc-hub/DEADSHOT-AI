package com.deadshot.ai.core.plugins

import com.deadshot.ai.core.brain.DataSensitivity
import com.deadshot.ai.core.mcp.McpAvailableTool
import com.deadshot.ai.core.mcp.McpToolRisk
import org.json.JSONObject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubNativePluginMarketplaceTest {
    @Test
    fun marketplacePublishesToolsOnlyAfterExplicitEnableAndRequiresApprovalForWrites() = runBlocking {
        val persistence = MemoryPersistence()
        val runtime = RecordingNativeRuntime()
        val manifest = GitHubNativePluginDefinition.manifest
        val manager = PluginMarketplaceManager(
            registry = PluginMarketplaceRegistry(persistence),
            catalogSource = GitHubNativePluginCatalogSource(),
            runtime = CompositePluginRuntimeAdapter(
                mapOf(PluginTransport.NATIVE_GITHUB to runtime)
            )
        )

        manager.refreshCatalog()
        assertTrue(manager.availableTools().isEmpty())
        manager.install(manifest.id, manifest.requiredPermissionIds)
        assertTrue(manager.availableTools().isEmpty())
        manager.enable(manifest.id)

        val tools = manager.availableTools()
        assertTrue(tools.any { it.name == "github.read_file" })
        assertTrue(tools.any { it.name == "github.create_pull_request" })

        var writeRejected = false
        try {
            manager.invoke(
                pluginId = manifest.id,
                toolId = "github.create_issue",
                arguments = JSONObject().put("owner", "owner").put("repository", "repo")
                    .put("title", "Issue"),
                ownerApproved = false,
                sensitivity = DataSensitivity.PUBLIC
            )
        } catch (_: IllegalStateException) {
            writeRejected = true
        }
        assertTrue(writeRejected)
        assertFalse(runtime.invocations.contains("github.create_issue"))

        val readReceipt = manager.invoke(
            pluginId = manifest.id,
            toolId = "github.list_branches",
            arguments = JSONObject().put("owner", "owner").put("repository", "repo"),
            ownerApproved = false,
            sensitivity = DataSensitivity.PERSONAL
        )
        assertTrue(readReceipt.untrusted)
        assertEquals("github.list_branches", readReceipt.toolId)

        val writeReceipt = manager.invoke(
            pluginId = manifest.id,
            toolId = "github.create_issue",
            arguments = JSONObject().put("owner", "owner").put("repository", "repo")
                .put("title", "Issue"),
            ownerApproved = true,
            sensitivity = DataSensitivity.PUBLIC
        )
        assertEquals("github.create_issue", writeReceipt.toolId)
        assertTrue(runtime.invocations.contains("github.create_issue"))
        assertEquals(2, runtime.invocations.size)

        manager.disable(manifest.id)
        assertTrue(manager.availableTools().isEmpty())
    }

    private class MemoryPersistence(
        private var records: List<InstalledPlugin> = emptyList()
    ) : PluginRegistryPersistence {
        override fun load(): List<InstalledPlugin> = records.toList()
        override fun save(records: List<InstalledPlugin>) {
            this.records = records.toList()
        }
    }

    private class RecordingNativeRuntime : PluginRuntimeAdapter {
        val invocations = mutableListOf<String>()

        override suspend fun enable(manifest: PluginManifest, approvedPermissionIds: Set<String>) = Unit
        override suspend fun disable(manifest: PluginManifest) = Unit
        override suspend fun uninstall(manifest: PluginManifest) = Unit

        override fun availableTools(manifest: PluginManifest): List<McpAvailableTool> =
            manifest.toolIds.map { id ->
                McpAvailableTool(
                    serverId = manifest.serverId,
                    name = id,
                    description = id,
                    risk = if (id in GitHubNativePluginDefinition.writeTools) {
                        McpToolRisk.HIGH_RISK
                    } else {
                        McpToolRisk.READ_ONLY
                    },
                    inputSchema = JSONObject().put("type", "object")
                )
            }

        override fun requiresOwnerApproval(manifest: PluginManifest, toolId: String): Boolean =
            toolId in GitHubNativePluginDefinition.writeTools

        override suspend fun invoke(
            manifest: PluginManifest,
            toolId: String,
            arguments: JSONObject,
            ownerApproved: Boolean,
            sensitivity: DataSensitivity
        ): PluginInvocationReceipt {
            invocations += toolId
            return PluginInvocationReceipt(
                pluginId = manifest.id,
                serverId = manifest.serverId,
                toolId = toolId,
                content = "fake native result",
                untrusted = true,
                completedAtEpochMillis = 1L
            )
        }
    }
}
