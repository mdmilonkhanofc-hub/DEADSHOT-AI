package com.deadshot.ai.core.mcp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class McpAuditEventTest {
    @Test
    fun auditEventContainsOnlyBoundedIdentifiersAndDigest() {
        val event = McpAuditEvent(
            serverId = "mcp-test",
            toolName = "document.export",
            outcome = McpAuditOutcome.TOOL_STARTED,
            risk = McpToolRisk.HIGH_RISK,
            payloadSha256 = "a".repeat(64)
        )
        assertEquals("mcp-test", event.serverId)
        assertEquals(McpAuditOutcome.TOOL_STARTED, event.outcome)
        assertEquals(64, event.payloadSha256?.length)
    }

    @Test
    fun auditEventRejectsUnboundedOrUnsafeValues() {
        assertThrows(IllegalArgumentException::class.java) {
            McpAuditEvent(serverId = "bad server id", toolName = "tool", outcome = McpAuditOutcome.TOOL_DENIED)
        }
        assertThrows(IllegalArgumentException::class.java) {
            McpAuditEvent(serverId = "mcp-test", toolName = "tool\\nsecret", outcome = McpAuditOutcome.TOOL_DENIED)
        }
        assertThrows(IllegalArgumentException::class.java) {
            McpAuditEvent(serverId = "mcp-test", toolName = "tool", outcome = McpAuditOutcome.TOOL_DENIED, payloadSha256 = "not-a-digest")
        }
    }
}
