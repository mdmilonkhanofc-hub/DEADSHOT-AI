package com.deadshot.ai.core.mcp

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class McpOAuthFailureCleanupPolicyTest {
    @Test
    fun onlyMarketplaceStagedConnectorsAreRemovedOnOAuthFailure() {
        assertTrue(McpOAuthFailureCleanupPolicy.shouldRemoveConfiguration(true))
        assertFalse(McpOAuthFailureCleanupPolicy.shouldRemoveConfiguration(false))
    }
}
