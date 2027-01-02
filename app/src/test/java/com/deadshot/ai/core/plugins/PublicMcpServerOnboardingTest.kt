package com.deadshot.ai.core.plugins

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PublicMcpServerOnboardingTest {
    private val listing = PublicMcpServerListing(
        name = "io.github.example/weather",
        title = "Weather",
        description = "A read-only weather MCP server.",
        version = "1.2.0",
        publisherNamespace = "io.github.example",
        status = "active",
        isLatest = true,
        publishedAt = null,
        updatedAt = null,
        remoteEndpoints = listOf("https://api.github.com/mcp", "https://api.github.com/mcp/v2"),
        repositoryUrl = "https://github.com/modelcontextprotocol/registry",
        websiteUrl = null
    )

    @Test
    fun preparesStableConnectorWithOnlyOwnerSelectedToolsAndLeastPrivilegeDefault() {
        val first = PublicMcpServerOnboarding.prepare(
            listing, "https://api.github.com/mcp",
            "weather.current, weather.forecast", "deadshot-public-client", "", false
        )
        val second = PublicMcpServerOnboarding.prepare(
            listing, "https://api.github.com/mcp",
            "weather.current;weather.forecast", "deadshot-public-client", "", false
        )
        assertEquals(first.serverId, second.serverId)
        assertEquals(setOf("weather.current", "weather.forecast"), first.approvedToolIds)
        assertTrue(first.serverId.startsWith("public-"))
        assertFalse(first.allowPersonalData)
    }

    @Test
    fun rejectsUnlistedEndpointAndInvalidToolIds() {
        assertTrue(runCatching {
            PublicMcpServerOnboarding.prepare(
                listing, "https://api.github.com/other",
                "weather.current", "client", "", false
            )
        }.isFailure)
        assertTrue(runCatching {
            PublicMcpServerOnboarding.prepare(
                listing, "https://api.github.com/mcp",
                "weather.current,../../secrets", "client", "", false
            )
        }.isFailure)
    }

    @Test
    fun rejectsInactiveListingAndMissingOAuthClientDetails() {
        assertTrue(runCatching {
            PublicMcpServerOnboarding.prepare(
                listing.copy(status = "deprecated"),
                "https://api.github.com/mcp", "weather.current", "client", "", false
            )
        }.isFailure)
        assertTrue(runCatching {
            PublicMcpServerOnboarding.prepare(
                listing, "https://api.github.com/mcp", "weather.current", "", "", false
            )
        }.isFailure)
    }

    @Test
    fun personalDataSharingIsNeverImplicit() {
        val prepared = PublicMcpServerOnboarding.prepare(
            listing, "https://api.github.com/mcp", "weather.current",
            "client", "", allowPersonalData = false
        )
        assertFalse(prepared.allowPersonalData)
    }
}
