package com.deadshot.ai.core.browser

import java.net.URI

/** Strict HTTPS-only address policy shared by browser navigation and redirects. */
object BrowserUrlPolicy {
    fun normalizeAddress(raw: String, maxLength: Int = 2_048): String? {
        val input = raw.trim()
        if (input.isBlank() || input.length > maxLength) return null
        val candidate = if (input.contains("://")) input else "https://$input"
        if (!isAllowedHttpsUrl(candidate)) return null
        val uri = runCatching { URI(candidate) }.getOrNull() ?: return null
        if (uri.host.isNullOrBlank() || uri.userInfo != null) return null
        return uri.toASCIIString()
    }

    fun isAllowedHttpsUrl(raw: String): Boolean {
        val uri = runCatching { URI(raw) }.getOrNull() ?: return false
        return uri.scheme.equals("https", ignoreCase = true) &&
            !uri.host.isNullOrBlank() &&
            uri.userInfo == null
    }
}
