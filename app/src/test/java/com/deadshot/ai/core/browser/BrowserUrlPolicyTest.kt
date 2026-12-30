package com.deadshot.ai.core.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserUrlPolicyTest {
    @Test fun normalizesBareDomainsToHttps() {
        assertEquals("https://example.com", BrowserUrlPolicy.normalizeAddress("example.com"))
        assertEquals("https://example.com/path", BrowserUrlPolicy.normalizeAddress("  example.com/path  "))
    }

    @Test fun acceptsOnlyHttpsUrlsWithAHostAndNoUserInfo() {
        assertTrue(BrowserUrlPolicy.isAllowedHttpsUrl("https://example.com"))
        assertTrue(BrowserUrlPolicy.isAllowedHttpsUrl("HTTPS://example.com/path"))
        assertFalse(BrowserUrlPolicy.isAllowedHttpsUrl("http://example.com"))
        assertFalse(BrowserUrlPolicy.isAllowedHttpsUrl("file:///sdcard/secret.txt"))
        assertFalse(BrowserUrlPolicy.isAllowedHttpsUrl("javascript:alert(1)"))
        assertFalse(BrowserUrlPolicy.isAllowedHttpsUrl("https://user:password@example.com"))
        assertFalse(BrowserUrlPolicy.isAllowedHttpsUrl("https:///missing-host"))
    }

    @Test fun rejectsInvalidOrOverlongAddresses() {
        assertNull(BrowserUrlPolicy.normalizeAddress(""))
        assertNull(BrowserUrlPolicy.normalizeAddress("http://example.com"))
        assertNull(BrowserUrlPolicy.normalizeAddress("javascript:alert(1)"))
        assertNull(BrowserUrlPolicy.normalizeAddress("https://user@example.com"))
        assertNull(BrowserUrlPolicy.normalizeAddress("x".repeat(2_049)))
    }
}
