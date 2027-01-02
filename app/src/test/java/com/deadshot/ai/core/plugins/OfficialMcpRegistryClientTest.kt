package com.deadshot.ai.core.plugins

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfficialMcpRegistryClientTest {
    @Test
    fun listingRequiresActiveLatestMetadataAndOnlyHttpsRemoteEndpoints() {
        val client = OfficialMcpRegistryClient()
        val listing = client.parseListing(row(
            status = "active",
            latest = true,
            remotes = JSONArray()
                .put(JSONObject().put("type", "streamable-http").put("url", "https://api.github.com/mcp"))
                .put(JSONObject().put("type", "sse").put("url", "http://api.github.com/sse"))
                .put(JSONObject().put("type", "streamable-http").put("url", "{baseUrl}/mcp"))
                .put(JSONObject().put("type", "sse").put("url", "https://user:pass@api.github.com/sse"))
        ))

        assertEquals("io.github.example/weather", listing?.name)
        assertEquals(1, listing?.remoteEndpoints?.size)
        assertEquals("https://api.github.com/mcp", listing?.remoteEndpoints?.single())
        assertTrue(listing?.isUntrusted == true)
    }

    @Test
    fun deprecatedDeletedAndNonLatestVersionsAreNotListed() {
        val client = OfficialMcpRegistryClient()
        assertNull(client.parseListing(row(status = "deprecated", latest = true)))
        assertNull(client.parseListing(row(status = "deleted", latest = true)))
        assertNull(client.parseListing(row(status = "active", latest = false)))
    }

    @Test
    fun registryMetadataIsReadFromOfficialEnvelopeNotPublisherMetadata() {
        val client = OfficialMcpRegistryClient()
        val value = row(status = "active", latest = true)
        value.getJSONObject("server").put("_meta", JSONObject()
            .put("io.modelcontextprotocol.registry/publisher-provided", JSONObject().put("status", "deleted")))
        val listing = client.parseListing(value)
        assertEquals("active", listing?.status)
        assertTrue(listing?.isLatest == true)
    }

    @Test
    fun publicSearchUsesLatestFilterAndOpaqueEncodedCursor() {
        val client = OfficialMcpRegistryClient()
        val url = client.buildListUrl("calendar tools", "cursor+/opaque")
        assertTrue(url.contains("version=latest"))
        assertTrue(url.contains("search=calendar%20tools"))
        assertTrue(url.contains("cursor=cursor%2B%2Fopaque"))
        assertFalse(url.contains("include_deleted=true"))
    }

    @Test
    fun publicSearchRejectsShortQueriesAndAcceptsEmptyInitialListing() {
        val client = OfficialMcpRegistryClient()
        listOf("x", "ab", "  ").forEach { query ->
            assertTrue(runCatching { client.buildListUrl(query) }.isFailure)
        }
        assertTrue(client.buildListUrl("mcp").contains("search=mcp"))
        assertTrue(client.buildListUrl("").contains("version=latest"))
    }

    @Test
    fun discoveryFollowsOpaquePaginationAndDeduplicatesServerVersions() = kotlinx.coroutines.runBlocking {
        val requests = mutableListOf<String>()
        val client = OfficialMcpRegistryClient(
            PublicMcpRegistryPageSource { url ->
                requests += url
                if (url.contains("cursor=")) {
                    JSONObject().put("servers", JSONArray().put(row("active", true)))
                } else {
                    JSONObject()
                        .put("servers", JSONArray().put(row("active", true)))
                        .put("metadata", JSONObject().put("nextCursor", "opaque-cursor-value"))
                }
            }
        )
        val results = client.discover("weather", maxResults = 5)
        assertEquals(1, results.size)
        assertEquals(2, requests.size)
        assertTrue(requests.last().contains("cursor=opaque-cursor-value"))
    }

    private fun row(
        status: String,
        latest: Boolean,
        remotes: JSONArray = JSONArray().put(
            JSONObject().put("type", "streamable-http").put("url", "https://api.github.com/mcp")
        )
    ) = JSONObject()
        .put("server", JSONObject()
            .put("name", "io.github.example/weather")
            .put("title", "Weather server")
            .put("description", "Read-only weather data server.")
            .put("version", "1.2.0")
            .put("remotes", remotes)
            .put("repository", JSONObject().put("url", "https://github.com/modelcontextprotocol/registry")))
        .put("_meta", JSONObject()
            .put("io.modelcontextprotocol.registry/official", JSONObject()
                .put("status", status)
                .put("isLatest", latest)
                .put("publishedAt", "2027-01-01T00:00:00Z")))
}
