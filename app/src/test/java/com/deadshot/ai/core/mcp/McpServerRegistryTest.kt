package com.deadshot.ai.core.mcp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class McpServerRegistryTest {
    private class MemoryPersistence : McpServerConfigurationPersistence {
        private var rows = emptyList<McpServerConfiguration>()
        override fun load(): List<McpServerConfiguration> = rows.toList()
        override fun save(configurations: List<McpServerConfiguration>) {
            rows = configurations.toList()
        }
    }

    private fun config() = McpServerConfiguration(
        serverId = "youtube-mcp",
        endpoint = "https://mcp.example.com/mcp",
        approvedToolIds = setOf("channel.read", "draft.create", "video.publish", "video.delete"),
        ownerApprovedAtEpochMs = System.currentTimeMillis(),
        enabled = true,
        readOnlyToolIds = setOf("channel.read"),
        lowRiskToolIds = setOf("draft.create"),
        allowPersonalData = true
    )

    @Test
    fun assignsRiskOnlyFromOwnerConfiguredToolSets() {
        val registry = McpServerRegistry()
        registry.approve(config())
        val saved = requireNotNull(registry.get("youtube-mcp"))

        assertEquals(McpToolRisk.READ_ONLY, saved.riskOf("channel.read"))
        assertEquals(McpToolRisk.LOW_RISK_WRITE, saved.riskOf("draft.create"))
        assertEquals(McpToolRisk.HIGH_RISK, saved.riskOf("video.publish"))
        assertEquals(McpToolRisk.HIGH_RISK, saved.riskOf("video.delete"))
        assertTrue(saved.requiresOwnerApproval("video.publish"))
        assertFalse(saved.requiresOwnerApproval("draft.create"))
    }

    @Test
    fun unknownToolNeverGetsAutomaticPermission() {
        val registry = McpServerRegistry()
        registry.approve(config())
        val saved = requireNotNull(registry.get("youtube-mcp"))
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            saved.riskOf("video.publish.improved")
        }
    }

    @Test
    fun registryPersistsApprovalAndDisableState() {
        val persistence = MemoryPersistence()
        val registry = McpServerRegistry(persistence)
        registry.approve(config())
        assertEquals(1, persistence.load().size)

        val restored = McpServerRegistry(persistence)
        assertEquals(setOf("channel.read", "draft.create", "video.publish", "video.delete"),
            restored.get("youtube-mcp")?.approvedToolIds)
        assertTrue(restored.get("youtube-mcp")?.allowPersonalData ?: false)

        restored.disable("youtube-mcp")
        assertFalse(McpServerRegistry(persistence).get("youtube-mcp")?.enabled ?: true)
    }

    @Test
    fun configurationAcceptsMoreThanFormerOneHundredToolCeiling() {
        val names = (1..150).map { "tool.$it" }.toSet()
        val configuration = McpServerConfiguration(
            serverId = "large-tool-set",
            endpoint = "https://mcp.example.com/mcp",
            approvedToolIds = names,
            ownerApprovedAtEpochMs = System.currentTimeMillis(),
            enabled = true,
            readOnlyToolIds = names,
            allowPersonalData = true
        )

        assertEquals(150, configuration.approvedToolIds.size)
        assertTrue(configuration.allowPersonalData)
    }

    @Test
    fun disablingAndRemovingServerPreservesTransactionalState() {
        val persistence = MemoryPersistence()
        val registry = McpServerRegistry(persistence)
        registry.approve(config())
        registry.disable("youtube-mcp")
        assertFalse(requireNotNull(registry.get("youtube-mcp")).enabled)
        assertTrue(registry.remove("youtube-mcp"))
        assertTrue(registry.all().isEmpty())
    }

    @Test
    fun readOnlyAndLowRiskSetsMustBeDisjointAndInsideAllowlist() {
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            McpServerConfiguration(
                serverId = "invalid-overlap",
                endpoint = "https://mcp.example.com",
                approvedToolIds = setOf("same"),
                ownerApprovedAtEpochMs = System.currentTimeMillis(),
                enabled = true,
                readOnlyToolIds = setOf("same"),
                lowRiskToolIds = setOf("same")
            )
        }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            McpServerConfiguration(
                serverId = "invalid-extra",
                endpoint = "https://mcp.example.com",
                approvedToolIds = setOf("read"),
                ownerApprovedAtEpochMs = System.currentTimeMillis(),
                enabled = true,
                readOnlyToolIds = setOf("read"),
                lowRiskToolIds = setOf("not-approved")
            )
        }
    }
}
