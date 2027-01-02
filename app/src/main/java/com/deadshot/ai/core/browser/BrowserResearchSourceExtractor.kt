package com.deadshot.ai.core.browser

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale

/** A candidate source link extracted from an untrusted search-results page. */
data class BrowserResearchSource(
    val title: String,
    val url: String,
    val host: String
)

/**
 * Extracts a small set of independent public HTTPS sources from the pinned
 * browser's explicit SOURCE LINKS section. Search snippets are never treated as
 * evidence, and known DuckDuckGo redirect URLs are unwrapped before validation.
 */
object BrowserResearchSourceExtractor {
    private const val SOURCE_LINKS_MARKER = "SOURCE LINKS (unverified search/page links):"
    private val searchHosts = setOf(
        "duckduckgo.com",
        "html.duckduckgo.com",
        "www.duckduckgo.com"
    )

    fun extract(searchPage: String, maxSources: Int = 3): List<BrowserResearchSource> {
        require(maxSources in 1..5) { "Research source limit must be between one and five." }
        val section = searchPage.substringAfter(SOURCE_LINKS_MARKER, "")
        if (section.isBlank()) return emptyList()

        val seenHosts = HashSet<String>()
        return section.lineSequence()
            .mapNotNull(::parseSourceLine)
            .filter { source -> seenHosts.add(source.host) }
            .take(maxSources)
            .toList()
    }

    private fun parseSourceLine(line: String): BrowserResearchSource? {
        val cleaned = line.trim().removePrefix("-").trim()
        val separator = cleaned.lastIndexOf(" — ")
        if (separator <= 0 || separator >= cleaned.lastIndex - 8) return null

        val title = cleaned.substring(0, separator).trim()
            .replace(Regex("\\s+"), " ")
            .take(160)
        val rawUrl = cleaned.substring(separator + 3).trim()
        if (title.isBlank() || rawUrl.length !in 1..2_048) return null

        val normalized = normalizeCandidate(rawUrl) ?: return null
        val uri = runCatching { URI(normalized) }.getOrNull() ?: return null
        val host = uri.host?.lowercase(Locale.ROOT) ?: return null
        if (host in searchHosts || !BrowserUrlPolicy.isAllowedHttpsUrl(normalized)) return null
        return BrowserResearchSource(title = title, url = normalized, host = host)
    }

    private fun normalizeCandidate(rawUrl: String): String? {
        val outer = runCatching { URI(rawUrl) }.getOrNull() ?: return null
        if (!outer.scheme.equals("https", ignoreCase = true) || outer.userInfo != null) return null
        val outerHost = outer.host?.lowercase(Locale.ROOT) ?: return null
        if (outerHost !in searchHosts) return BrowserUrlPolicy.normalizeAddress(rawUrl)

        // DuckDuckGo's HTML results may expose /l/?uddg=<encoded target> links.
        val encodedTarget = outer.rawQuery.orEmpty()
            .split('&')
            .firstOrNull { it.substringBefore('=').equals("uddg", ignoreCase = true) }
            ?.substringAfter('=', "")
            ?.takeIf { it.isNotBlank() }
            ?: return null
        val decodedTarget = runCatching {
            URLDecoder.decode(encodedTarget, StandardCharsets.UTF_8.name())
        }.getOrNull() ?: return null
        return BrowserUrlPolicy.normalizeAddress(decodedTarget)
    }
}
