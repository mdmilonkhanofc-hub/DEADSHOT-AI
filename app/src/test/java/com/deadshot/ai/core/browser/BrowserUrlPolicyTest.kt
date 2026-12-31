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

    @Test fun rejectsPrivateLocalAndReservedDestinations() {
        val blocked = listOf(
            "https://127.0.0.1",
            "https://10.1.2.3",
            "https://172.16.0.1",
            "https://192.168.1.10",
            "https://169.254.169.254",
            "https://100.64.0.1",
            "https://198.18.0.1",
            "https://192.0.2.1",
            "https://224.0.0.1",
            "https://[::1]",
            "https://[fc00::1]",
            "https://[fe80::1]",
            "https://[2001:db8::1]",
            "https://[2001:db8:1::1]",
            "https://[2001:2::1]",
            "https://localhost",
            "https://printer.local",
            "https://metadata.google.internal",
            "https://service.home.arpa",
            "https://test.example"
        )
        blocked.forEach { assertFalse("Should reject $it", BrowserUrlPolicy.isAllowedHttpsUrl(it)) }
        blocked.forEach { assertNull(BrowserUrlPolicy.normalizeAddress(it)) }
    }

    @Test fun acceptsPublicIpv4AndIpv6Destinations() {
        assertTrue(BrowserUrlPolicy.isAllowedHttpsUrl("https://1.1.1.1/dns-query"))
        assertTrue(BrowserUrlPolicy.isAllowedHttpsUrl("https://[2606:4700:4700::1111]/"))
    }

    @Test fun rejectsInvalidOrOverlongAddresses() {
        assertNull(BrowserUrlPolicy.normalizeAddress(""))
        assertNull(BrowserUrlPolicy.normalizeAddress("http://example.com"))
        assertNull(BrowserUrlPolicy.normalizeAddress("javascript:alert(1)"))
        assertNull(BrowserUrlPolicy.normalizeAddress("https://user@example.com"))
        assertNull(BrowserUrlPolicy.normalizeAddress("x".repeat(2_049)))
    }
}
