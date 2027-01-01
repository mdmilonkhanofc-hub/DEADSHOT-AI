package com.deadshot.ai.core.mcp

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class McpToolActionApprovalTest {
    @Test
    fun approvalMatchesOnlyItsExactServerToolAndPayload() {
        val now = System.currentTimeMillis()
        val approval = McpToolActionApproval(
            serverId = "creator-server",
            toolName = "publish_video",
            payloadSha256 = "a".repeat(64),
            approvedAtEpochMillis = now,
            expiresAtEpochMillis = now + 60_000L,
            ownerConfirmed = true
        )

        assertTrue(approval.matches("creator-server", "publish_video", "a".repeat(64), now + 1L))
        assertFalse(approval.matches("other-server", "publish_video", "a".repeat(64), now + 1L))
        assertFalse(approval.matches("creator-server", "delete_video", "a".repeat(64), now + 1L))
        assertFalse(approval.matches("creator-server", "publish_video", "b".repeat(64), now + 1L))
    }

    @Test
    fun rejectsExpiredUnconfirmedAndFarFutureApprovals() {
        val now = System.currentTimeMillis()
        val expired = McpToolActionApproval(
            "creator-server", "publish_video", "a".repeat(64),
            now - 120_000L, now - 1L, true
        )
        val unconfirmed = McpToolActionApproval(
            "creator-server", "publish_video", "a".repeat(64),
            now, now + 60_000L, false
        )
        val farFuture = McpToolActionApproval(
            "creator-server", "publish_video", "a".repeat(64),
            now + 120_000L, now + 180_000L, true
        )

        assertFalse(expired.matches("creator-server", "publish_video", "a".repeat(64), now))
        assertFalse(unconfirmed.matches("creator-server", "publish_video", "a".repeat(64), now))
        assertFalse(farFuture.matches("creator-server", "publish_video", "a".repeat(64), now))
    }
}
