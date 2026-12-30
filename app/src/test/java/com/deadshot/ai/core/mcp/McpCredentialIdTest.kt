package com.deadshot.ai.core.mcp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class McpCredentialIdTest {
    @Test
    fun producesStableOpaqueVaultIdentifiers() {
        val first = McpCredentialId.forServer("youtube-mcp")
        val second = McpCredentialId.forServer("youtube-mcp")
        assertEquals(first, second)
        assertTrue(first.startsWith("mcp."))
        assertTrue(first.matches(Regex("mcp\\.[0-9a-f]{40}")))
        assertFalse(first.contains("youtube"))
    }

    @Test
    fun separatesDifferentServerCredentials() {
        assertNotEquals(
            McpCredentialId.forServer("youtube-mcp"),
            McpCredentialId.forServer("github-mcp")
        )
    }

    @Test
    fun rejectsInvalidServerIds() {
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            McpCredentialId.forServer("bad/server")
        }
    }
}
