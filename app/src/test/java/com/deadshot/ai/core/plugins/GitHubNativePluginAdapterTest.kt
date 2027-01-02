package com.deadshot.ai.core.plugins

import com.deadshot.ai.core.github.GitHubRestClient
import com.deadshot.ai.core.mcp.McpToolRisk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubNativePluginAdapterTest {
    private val adapter = GitHubNativePluginRuntimeAdapter(GitHubRestClient { null })

    @Test
    fun builtInCatalogPublishesFixedNativeGitHubDefinition() {
        val manifest = GitHubNativePluginCatalogSource().discover().single()

        manifest.validate()
        assertEquals(PluginTransport.NATIVE_GITHUB, manifest.transport)
        assertEquals(GitHubNativePluginDefinition.PLUGIN_ID, manifest.id)
        assertEquals(GitHubNativePluginDefinition.SERVER_ID, manifest.serverId)
        assertEquals(GitHubNativePluginDefinition.API_HOST, manifest.endpointHost)
        assertTrue(manifest.requiredPermissionIds.containsAll(
            setOf("github.read", "github.write", "github.private_repositories")
        ))
        assertEquals(GitHubNativePluginDefinition.allTools, manifest.toolIds)
    }

    @Test
    fun nativeManifestCannotChangeItsBuiltInIdentityOrApiHost() {
        val manifest = GitHubNativePluginDefinition.manifest

        assertThrows(IllegalArgumentException::class.java) {
            manifest.copy(id = "native.attacker").validate()
        }
        assertThrows(IllegalArgumentException::class.java) {
            manifest.copy(endpointHost = "api.attacker.example").validate()
        }
        assertThrows(IllegalArgumentException::class.java) {
            manifest.copy(serverId = "attacker-server").validate()
        }
    }

    @Test
    fun writeToolsCannotBeDeclaredWithoutAnExplicitWritePermission() {
        val manifest = GitHubNativePluginDefinition.manifest.copy(
            requiredPermissionIds = setOf("github.read", "github.private_repositories")
        )

        assertThrows(IllegalArgumentException::class.java) { manifest.validate() }
    }

    @Test
    fun runtimeExposesOnlyManifestDeclaredToolsWithClosedSchemasAndRisk() {
        val manifest = GitHubNativePluginDefinition.manifest.copy(
            toolIds = setOf("github.verify_identity", "github.write_file")
        )
        val tools = adapter.availableTools(manifest)

        assertEquals(setOf("github.verify_identity", "github.write_file"), tools.map { it.name }.toSet())
        assertTrue(tools.all { it.serverId == GitHubNativePluginDefinition.SERVER_ID })
        assertFalse(tools.single { it.name == "github.verify_identity" }.inputSchema
            .getBoolean("additionalProperties"))
        val write = tools.single { it.name == "github.write_file" }
        assertEquals(McpToolRisk.HIGH_RISK, write.risk)
        assertTrue(write.inputSchema.getJSONArray("required").toString().contains("content"))
        assertTrue(write.inputSchema.getJSONObject("properties").has("fileSha"))
    }

    @Test
    fun readsDoNotRequireMutationApprovalButEveryWriteToolDoes() {
        val manifest = GitHubNativePluginDefinition.manifest

        assertFalse(adapter.requiresOwnerApproval(manifest, "github.list_branches"))
        assertFalse(adapter.requiresOwnerApproval(manifest, "github.read_file"))
        assertTrue(adapter.requiresOwnerApproval(manifest, "github.create_branch"))
        assertTrue(adapter.requiresOwnerApproval(manifest, "github.write_file"))
        assertTrue(adapter.requiresOwnerApproval(manifest, "github.create_issue"))
        assertTrue(adapter.requiresOwnerApproval(manifest, "github.create_pull_request"))
        assertTrue(adapter.requiresOwnerApproval(manifest, "github.unknown"))
    }
}
