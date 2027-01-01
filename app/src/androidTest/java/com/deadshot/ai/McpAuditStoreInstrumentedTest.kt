package com.deadshot.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.deadshot.ai.core.mcp.EncryptedMcpAuditStore
import com.deadshot.ai.core.mcp.McpAuditEvent
import com.deadshot.ai.core.mcp.McpAuditOutcome
import com.deadshot.ai.core.mcp.McpToolRisk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class McpAuditStoreInstrumentedTest {
    @Test
    fun auditEventsSurviveReloadWithOnlyMetadataAndPayloadDigest() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = EncryptedMcpAuditStore(context)
        val digest = "b".repeat(64)
        val event = McpAuditEvent(
            serverId = "audit-test",
            toolName = "report.export",
            outcome = McpAuditOutcome.TOOL_SUCCEEDED,
            risk = McpToolRisk.HIGH_RISK,
            payloadSha256 = digest
        )
        store.record(event)

        val restored = store.recent(20).last { it.eventId == event.eventId }
        assertEquals(event.serverId, restored.serverId)
        assertEquals(event.toolName, restored.toolName)
        assertEquals(event.outcome, restored.outcome)
        assertEquals(event.risk, restored.risk)
        assertEquals(digest, restored.payloadSha256)
        assertTrue(restored.eventId.isNotBlank())
    }
}
