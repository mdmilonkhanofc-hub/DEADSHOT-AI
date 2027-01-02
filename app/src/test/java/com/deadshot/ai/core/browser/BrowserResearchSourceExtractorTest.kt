package com.deadshot.ai.core.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

class BrowserResearchSourceExtractorTest {
    @Test
    fun extractsOnlyValidatedHttpsSourcesFromTheExplicitLinksSection() {
        val page = """
            URL: https://html.duckduckgo.com/html/?q=research
            TITLE: Search results
            VISIBLE_TEXT: Search result snippets are not evidence.
            SOURCE LINKS (unverified search/page links):
            - Official report — https://agency.example.org/reports/2027
            - Unsafe protocol — http://unsafe.example.org/report
            - Local endpoint — https://127.0.0.1/private
            - Search engine self-link — https://duckduckgo.com/about
        """.trimIndent()

        val sources = BrowserResearchSourceExtractor.extract(page)

        assertEquals(1, sources.size)
        assertEquals("Official report", sources.single().title)
        assertEquals("https://agency.example.org/reports/2027", sources.single().url)
        assertEquals("agency.example.org", sources.single().host)
    }

    @Test
    fun unwrapsDuckDuckGoRedirectsBeforeApplyingTheHttpsHostPolicy() {
        val target = "https://security.example.org/advisory?id=42"
        val encoded = URLEncoder.encode(target, StandardCharsets.UTF_8.name())
        val page = """
            SOURCE LINKS (unverified search/page links):
            - Security advisory — https://duckduckgo.com/l/?uddg=$encoded&rut=tracking
        """.trimIndent()

        val source = BrowserResearchSourceExtractor.extract(page).single()

        assertEquals(target, source.url)
        assertEquals("security.example.org", source.host)
    }

    @Test
    fun limitsResultsToIndependentHostsAndDoesNotInventLinks() {
        val page = """
            SOURCE LINKS (unverified search/page links):
            - First report — https://news.example.org/one
            - Same publisher follow-up — https://news.example.org/two
            - Second publisher — https://research.example.net/brief
            - Third publisher — https://archive.example.com/item
        """.trimIndent()

        val sources = BrowserResearchSourceExtractor.extract(page, maxSources = 2)

        assertEquals(
            listOf("news.example.org", "research.example.net"),
            sources.map { it.host }
        )
        assertTrue(BrowserResearchSourceExtractor.extract("No links were supplied.").isEmpty())
    }
}
