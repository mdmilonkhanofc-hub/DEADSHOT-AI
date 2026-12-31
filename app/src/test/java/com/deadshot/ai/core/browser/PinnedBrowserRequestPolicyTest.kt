package com.deadshot.ai.core.browser

import java.net.URI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class PinnedBrowserRequestPolicyTest {
    @Test
    fun allowsOnlyPublicHttpsOnTheStandardTlsPort() {
        val uri = PinnedBrowserRequestPolicy.requirePublicHttps(URI("https://example.com/research?q=1"))
        assertEquals("https", uri.scheme)
        assertEquals("example.com", uri.host)
        assertTrue(PinnedBrowserRequestPolicy.isReadOnlyMethod("GET"))
        assertTrue(PinnedBrowserRequestPolicy.isReadOnlyMethod("HEAD"))
    }

    @Test
    fun rejectsHttpPrivateLocalUserInfoAndNonStandardPorts() {
        val blocked = listOf(
            "http://example.com/",
            "https://127.0.0.1/",
            "https://10.0.0.8/",
            "https://169.254.169.254/",
            "https://192.168.1.1/",
            "https://localhost/",
            "https://user@example.com/",
            "https://example.com:8443/",
            "https://example.com:2375/",
            "https://[::1]/",
            "https://[fc00::1]/"
        )
        blocked.forEach { value ->
            assertThrows("Should block $value", IllegalArgumentException::class.java) {
                PinnedBrowserRequestPolicy.requirePublicHttps(URI(value))
            }
        }
    }

    @Test
    fun resolvesRelativeRedirectAndValidatesEachNewDestination() {
        val current = URI("https://example.com/a/b")
        assertEquals(
            URI("https://example.com/next"),
            PinnedBrowserRequestPolicy.resolveRedirect(current, "../next")
        )
        assertEquals(
            URI("https://other.example/path"),
            PinnedBrowserRequestPolicy.resolveRedirect(current, "https://other.example/path")
        )
    }

    @Test
    fun blocksHttpsDowngradeLocalRedirectAndCredentialRedirect() {
        val current = URI("https://example.com/start")
        listOf(
            "http://example.com/next",
            "https://127.0.0.1/admin",
            "https://169.254.169.254/latest/meta-data/",
            "https://user:secret@other.example/",
            "https://other.example:8080/"
        ).forEach { location ->
            assertThrows("Should block redirect $location", IllegalArgumentException::class.java) {
                PinnedBrowserRequestPolicy.resolveRedirect(current, location)
            }
        }
    }

    @Test
    fun blocksCrLfAndOverlongRedirectLocations() {
        val current = URI("https://example.com/start")
        assertThrows(IllegalArgumentException::class.java) {
            PinnedBrowserRequestPolicy.resolveRedirect(current, "https://example.com/\r\nHeader: x")
        }
        assertThrows(IllegalArgumentException::class.java) {
            PinnedBrowserRequestPolicy.resolveRedirect(current, "x".repeat(4_097))
        }
    }

    @Test
    fun allowsOnlyReadOnlyHttpMethods() {
        listOf("POST", "PUT", "PATCH", "DELETE", "OPTIONS", "CONNECT", "TRACE").forEach {
            assertFalse("Should block method $it", PinnedBrowserRequestPolicy.isReadOnlyMethod(it))
        }
        assertTrue(PinnedBrowserRequestPolicy.isReadOnlyMethod("get"))
    }
}
