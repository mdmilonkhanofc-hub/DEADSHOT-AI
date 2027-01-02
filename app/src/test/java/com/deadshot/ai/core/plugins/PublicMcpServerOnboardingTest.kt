package com.deadshot.ai.core.plugins

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
    fun preparesStableConnectionFromThePublishedListingWithoutManualInputs() {
        val first = PublicMcpServerOnboarding.prepareAutomatically(listing, allowPersonalData = false)
        val second = PublicMcpServerOnboarding.prepareAutomatically(listing, allowPersonalData = false)

        assertEquals(first.serverId, second.serverId)
        assertTrue(first.serverId.startsWith("app-"))
        assertEquals("https://api.github.com/mcp", first.endpoint)
        assertTrue(first.approvedToolIds.isEmpty())
        assertEquals("", first.oauthClientId)
        assertEquals(PublicMcpServerOnboarding.CLIENT_METADATA_URL, first.oauthClientMetadataUrl)
        assertFalse(first.allowPersonalData)
    }

    @Test
    fun endpointAndConnectionIdentityAreDerivedOnlyFromTheSelectedListing() {
        val first = PublicMcpServerOnboarding.prepareAutomatically(listing, allowPersonalData = false)
        val differentEndpointListing = listing.copy(
            remoteEndpoints = listOf("https://weather.example.org/mcp")
        )
        val second = PublicMcpServerOnboarding.prepareAutomatically(
            differentEndpointListing,
            allowPersonalData = false
        )

        assertEquals("https://weather.example.org/mcp", second.endpoint)
        assertNotEquals(first.serverId, second.serverId)
    }

    @Test
    fun rejectsInactiveNonLatestInvalidAndEndpointlessListings() {
        assertTrue(runCatching {
            PublicMcpServerOnboarding.prepareAutomatically(
                listing.copy(status = "deprecated"),
                allowPersonalData = false
            )
        }.isFailure)
        assertTrue(runCatching {
            PublicMcpServerOnboarding.prepareAutomatically(
                listing.copy(isLatest = false),
                allowPersonalData = false
            )
        }.isFailure)
        assertTrue(runCatching {
            PublicMcpServerOnboarding.prepareAutomatically(
                listing.copy(name = "invalid-name"),
                allowPersonalData = false
            )
        }.isFailure)
        assertTrue(runCatching {
            PublicMcpServerOnboarding.prepareAutomatically(
                listing.copy(remoteEndpoints = emptyList()),
                allowPersonalData = false
            )
        }.isFailure)
        assertTrue(runCatching {
            PublicMcpServerOnboarding.prepareAutomatically(
                listing.copy(remoteEndpoints = listOf("http://weather.example.org/mcp")),
                allowPersonalData = false
            )
        }.isFailure)
    }

    @Test
    fun personalDataConsentIsOnlyEnabledWhenExplicitlySelected() {
        val denied = PublicMcpServerOnboarding.prepareAutomatically(
            listing,
            allowPersonalData = false
        )
        val approved = PublicMcpServerOnboarding.prepareAutomatically(
            listing,
            allowPersonalData = true
        )

        assertFalse(denied.allowPersonalData)
        assertTrue(approved.allowPersonalData)
    }
}
