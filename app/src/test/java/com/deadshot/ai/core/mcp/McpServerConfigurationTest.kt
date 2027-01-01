package com.deadshot.ai.core.mcp

import org.junit.Assert.assertThrows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class McpServerConfigurationTest {
    @Test fun legacySchemaDoesNotCountImplicitPersonalDataSharingAsConsent() {
        assertFalse(McpConfigurationCompatibility.personalDataConsent(1, true))
        assertFalse(McpConfigurationCompatibility.personalDataConsent(2, false))
        assertTrue(McpConfigurationCompatibility.personalDataConsent(2, true))
    }

    @Test fun rejectsHttpAndEmbeddedCredentials() {
        assertThrows(IllegalArgumentException::class.java) {
            McpServerConfiguration("sample-server", "http://example.com/mcp", setOf("read"), 1L, true)
        }
        assertThrows(IllegalArgumentException::class.java) {
            McpServerConfiguration("sample-server", "https://user:pass@example.com/mcp", setOf("read"), 1L, true)
        }
    }

    @Test fun rejectsPrivateLocalAndReservedMcpDestinations() {
        val blocked = listOf(
            "https://127.0.0.1/mcp",
            "https://10.0.0.8/mcp",
            "https://172.20.1.2/mcp",
            "https://192.168.1.2/mcp",
            "https://169.254.169.254/mcp",
            "https://[::1]/mcp",
            "https://[fc00::1]/mcp",
            "https://mcp.local/mcp",
            "https://mcp.internal/mcp"
        )
        blocked.forEach { endpoint ->
            assertThrows(IllegalArgumentException::class.java) {
                McpServerConfiguration(
                    "sample-server", endpoint, setOf("read"), System.currentTimeMillis(), true
                )
            }
        }
    }

    @Test fun rejectsEmptyToolAllowlist() {
        val config = McpServerConfiguration(
            "sample-server", "https://example.com/mcp", emptySet(), System.currentTimeMillis(), true
        )
        assertThrows(IllegalArgumentException::class.java) {
            McpServerRegistry().approve(config)
        }
    }
    @Test fun distinguishesReadOnlyLowRiskAndHighRiskTools() {
        val config = McpServerConfiguration(
            serverId = "sample-server",
            endpoint = "https://example.com/mcp",
            approvedToolIds = setOf("search", "create_draft", "publish_video", "delete_asset"),
            ownerApprovedAtEpochMs = System.currentTimeMillis(),
            enabled = true,
            readOnlyToolIds = setOf("search"),
            lowRiskToolIds = setOf("create_draft")
        )

        assertEquals(McpToolRisk.READ_ONLY, config.riskOf("search"))
        assertEquals(McpToolRisk.LOW_RISK_WRITE, config.riskOf("create_draft"))
        assertEquals(McpToolRisk.HIGH_RISK, config.riskOf("publish_video"))
        assertEquals(McpToolRisk.HIGH_RISK, config.riskOf("delete_asset"))
        assertFalse(config.requiresOwnerApproval("search"))
        assertFalse(config.requiresOwnerApproval("create_draft"))
        assertTrue(config.requiresOwnerApproval("publish_video"))
        assertTrue(config.requiresOwnerApproval("delete_asset"))
    }

    @Test fun rejectsLowRiskClassificationOutsideAllowlist() {
        assertThrows(IllegalArgumentException::class.java) {
            McpServerConfiguration(
                "sample-server", "https://example.com/mcp",
                setOf("search"), System.currentTimeMillis(), true,
                lowRiskToolIds = setOf("create_draft")
            )
        }
    }

    @Test fun rejectsConflictingReadOnlyAndLowRiskClassifications() {
        assertThrows(IllegalArgumentException::class.java) {
            McpServerConfiguration(
                "sample-server", "https://example.com/mcp",
                setOf("search"), System.currentTimeMillis(), true,
                readOnlyToolIds = setOf("search"),
                lowRiskToolIds = setOf("search")
            )
        }
    }

    @Test fun unknownAndUnapprovedToolsCannotReceiveAnAutomaticRiskClass() {
        val config = McpServerConfiguration(
            "sample-server", "https://example.com/mcp",
            setOf("search"), System.currentTimeMillis(), true,
            readOnlyToolIds = setOf("search")
        )
        assertThrows(IllegalArgumentException::class.java) {
            config.riskOf("publish_video")
        }
    }

}
