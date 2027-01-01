package com.deadshot.ai.core.mcp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class McpOAuthDiscoveryPolicyTest {
    @Test
    fun acceptsOnlyPublicHttpsAuthorizationResources() {
        assertEquals("https", validatePublicHttpsUrl("https://auth.example.com/authorize", false).scheme)
        assertThrows(IllegalArgumentException::class.java) {
            validatePublicHttpsUrl("http://auth.example.com/authorize", false)
        }
        assertThrows(IllegalArgumentException::class.java) {
            validatePublicHttpsUrl("https://user:pass@auth.example.com/authorize", false)
        }
        assertThrows(IllegalArgumentException::class.java) {
            validatePublicHttpsUrl("https://127.0.0.1/authorize", false)
        }
        assertThrows(IllegalArgumentException::class.java) {
            validatePublicHttpsUrl("https://auth.example.com/authorize#fragment", false)
        }
    }

    @Test
    fun metadataUrlsCannotCarryQueriesButAuthorizationAndTokenEndpointsCan() {
        assertThrows(IllegalArgumentException::class.java) {
            validatePublicHttpsUrl("https://auth.example.com/.well-known/openid-configuration?x=1", false)
        }
        assertEquals(
            "https://auth.example.com/token?tenant=1",
            validatePublicHttpsUrl("https://auth.example.com/token?tenant=1", true).toString()
        )
    }
}
