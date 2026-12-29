package com.deadshot.ai.core.mcp

import org.junit.Assert.assertThrows
import org.junit.Test

class McpServerConfigurationTest {
    @Test fun rejectsHttpAndEmbeddedCredentials() {
        assertThrows(IllegalArgumentException::class.java) {
            McpServerConfiguration("sample-server", "http://example.com/mcp", setOf("read"), 1L, true)
        }
        assertThrows(IllegalArgumentException::class.java) {
            McpServerConfiguration("sample-server", "https://user:pass@example.com/mcp", setOf("read"), 1L, true)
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
}
