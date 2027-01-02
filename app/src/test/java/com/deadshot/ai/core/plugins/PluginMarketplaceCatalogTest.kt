package com.deadshot.ai.core.plugins

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginMarketplaceCatalogTest {
    @Test
    fun catalogueContainsOnlyOneCurrentlyConnectableIntegration() {
        val connectable = PluginMarketplaceCatalog.entries.filter {
            it.availability == PluginAvailability.CONNECTABLE
        }
        assertEquals(listOf("youtube"), connectable.map { it.id })
    }

    @Test
    fun searchMatchesNamesCategoriesAndCapabilities() {
        assertTrue(PluginMarketplaceCatalog.search("gmail").any { it.id == "gmail" })
        assertTrue(PluginMarketplaceCatalog.search("development").any { it.id == "github" })
        assertTrue(PluginMarketplaceCatalog.search("deployments").any { it.id == "vercel" })
    }

    @Test
    fun pendingPluginsAreNotReportedAsConnectable() {
        val github = requireNotNull(PluginMarketplaceCatalog.find("github"))
        assertFalse(github.availability == PluginAvailability.CONNECTABLE)
        assertTrue(github.availability == PluginAvailability.OFFICIAL_AUTH_REQUIRED)
    }

    @Test
    fun blankSearchReturnsTheWholeCatalogue() {
        assertEquals(PluginMarketplaceCatalog.entries.size, PluginMarketplaceCatalog.search(" ").size)
    }
}
