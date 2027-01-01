package com.deadshot.ai.core.providers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class GeminiFilesApiClientTest {
    @Test
    fun acceptsOnlyGoogleHttpsResumableUploadSessionUrls() {
        val url = validateGeminiUploadSessionUrl(
            "https://generativelanguage.googleapis.com/upload/v1beta/files?upload_id=opaque-session"
        )
        assertEquals("generativelanguage.googleapis.com", url.host)
        assertEquals("/upload/v1beta/files", url.path)
    }

    @Test
    fun rejectsUntrustedUploadSessionOriginsAndPaths() {
        listOf(
            "http://generativelanguage.googleapis.com/upload/v1beta/files?upload_id=x",
            "https://generativelanguage.com.evil.example/upload/v1beta/files?upload_id=x",
            "https://user@generativelanguage.googleapis.com/upload/v1beta/files?upload_id=x",
            "https://generativelanguage.googleapis.com:8443/upload/v1beta/files?upload_id=x",
            "https://generativelanguage.googleapis.com/other?upload_id=x",
            "https://generativelanguage.googleapis.com/upload/v1beta/files"
        ).forEach { raw ->
            assertThrows(IllegalArgumentException::class.java) {
                validateGeminiUploadSessionUrl(raw)
            }
        }
    }

    @Test
    fun acceptsOnlyGoogleFilesResourceUris() {
        val raw = "https://generativelanguage.googleapis.com/v1beta/files/a1b2c3"
        assertEquals(raw, validateGeminiUploadedFileUri(raw))
    }

    @Test
    fun rejectsUntrustedOrMalformedFilesResourceUris() {
        listOf(
            "http://generativelanguage.googleapis.com/v1beta/files/a1b2c3",
            "https://evil.example/v1beta/files/a1b2c3",
            "https://generativelanguage.googleapis.com.evil.example/v1beta/files/a1b2c3",
            "https://user@generativelanguage.googleapis.com/v1beta/files/a1b2c3",
            "https://generativelanguage.googleapis.com:8443/v1beta/files/a1b2c3",
            "https://generativelanguage.googleapis.com/v1beta/files/a1b2c3?redirect=https://evil.example",
            "https://generativelanguage.googleapis.com/v1beta/files/../other"
        ).forEach { raw ->
            assertThrows(IllegalArgumentException::class.java) {
                validateGeminiUploadedFileUri(raw)
            }
        }
    }
}
