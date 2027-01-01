package com.deadshot.ai.core.mcp

import com.deadshot.ai.core.brain.DataSensitivity
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test

class McpToolGatewayPrivacyTest {
    @Test
    fun personalDataIsBlockedUntilOwnerConsentIsEnabled() = runBlocking {
        val gateway = gateway(allowPersonalData = false)
        val failure = runCatching {
            gateway.callTool(
                serverId = "privacy-server",
                toolName = "read",
                arguments = JSONObject(),
                ownerApproved = false,
                sensitivity = DataSensitivity.PERSONAL
            )
        }.exceptionOrNull()

        assertTrue(failure is IllegalArgumentException)
        assertTrue(failure?.message.orEmpty().contains("Personal data sharing is disabled"))
    }

    @Test
    fun publicDataDoesNotRequirePersonalDataConsent() = runBlocking {
        val gateway = gateway(allowPersonalData = false)
        val failure = runCatching {
            gateway.callTool(
                serverId = "privacy-server",
                toolName = "read",
                arguments = JSONObject(),
                ownerApproved = false,
                sensitivity = DataSensitivity.PUBLIC
            )
        }.exceptionOrNull()

        // The policy check permits PUBLIC; execution then stops because no remote
        // MCP handshake exists in this isolated policy test.
        assertTrue(failure is IllegalStateException)
        assertTrue(failure?.message.orEmpty().contains("handshake"))
    }

    @Test
    fun confidentialDataIsAlwaysBlockedFromRemoteMcp() = runBlocking {
        val gateway = gateway(allowPersonalData = true)
        val failure = runCatching {
            gateway.callTool(
                serverId = "privacy-server",
                toolName = "read",
                arguments = JSONObject(),
                ownerApproved = false,
                sensitivity = DataSensitivity.CONFIDENTIAL
            )
        }.exceptionOrNull()

        assertTrue(failure is SecurityException)
        assertTrue(failure?.message.orEmpty().contains("Confidential data is blocked"))
    }

    private fun gateway(allowPersonalData: Boolean): McpToolGateway {
        val registry = McpServerRegistry()
        registry.approve(
            McpServerConfiguration(
                serverId = "privacy-server",
                endpoint = "https://example.com/mcp",
                approvedToolIds = setOf("read"),
                ownerApprovedAtEpochMs = System.currentTimeMillis(),
                enabled = true,
                readOnlyToolIds = setOf("read"),
                allowPersonalData = allowPersonalData
            )
        )
        return McpToolGateway(registry, McpSecretProvider { null })
    }
}
