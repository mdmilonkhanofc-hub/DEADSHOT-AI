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

    @Test
    fun requestedServiceFamiliesAreRepresentedInTheSingleCatalogue() {
        val ids = PluginMarketplaceCatalog.entries.map { it.id }.toSet()
        listOf(
            "google-docs", "google-sheets", "google-keep", "google-tasks",
            "outlook", "onedrive", "microsoft-teams", "word", "excel",
            "powerpoint", "microsoft-todo", "sharepoint", "clickup", "ticktick",
            "monday", "linear", "bitbucket", "netlify", "box", "make", "ifttt",
            "together-ai", "jira", "salesforce", "groq", "google-chat"
        ).forEach { assertTrue("Missing catalogue entry: $it", it in ids) }
    }

    @Test
    fun catalogueIdsAreUniqueAndPendingAdaptersAreNeverMarkedAvailable() {
        val ids = PluginMarketplaceCatalog.entries.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(
            PluginMarketplaceCatalog.entries
                .filter { it.id != "youtube" }
                .all { it.availability != PluginAvailability.CONNECTABLE }
        )
    }
}
