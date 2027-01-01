package com.deadshot.ai.core.providers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class GeminiFilesApiClientTest {
    @Test
    fun uploadStatusMustMatchTheExpectedIntermediateOrFinalState() {
        assertEquals("active", expectedGeminiUploadStatus(false))
        assertEquals("final", expectedGeminiUploadStatus(true))
        assertEquals(true, isGeminiUploadChunkAccepted("active", false))
        assertEquals(true, isGeminiUploadChunkAccepted("FINAL", true))
        assertEquals(false, isGeminiUploadChunkAccepted("final", false))
        assertEquals(false, isGeminiUploadChunkAccepted("active", true))
        assertEquals(false, isGeminiUploadChunkAccepted(null, false))
    }

    @Test
    fun missingUploadStatusRetriesOnlyWithinTheConfiguredAttemptBudget() {
        assertEquals(true, shouldRetryGeminiUploadChunk(null, 0, 3))
        assertEquals(true, shouldRetryGeminiUploadChunk("", 1, 3))
        assertEquals(false, shouldRetryGeminiUploadChunk(null, 2, 3))
        assertEquals(false, shouldRetryGeminiUploadChunk("active", 0, 3))
        assertThrows(IllegalArgumentException::class.java) {
            shouldRetryGeminiUploadChunk(null, 0, 0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            shouldRetryGeminiUploadChunk(null, 3, 3)
        }
    }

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
    fun fileBackedMediaUsesValidatedUriInsteadOfInliningBytes() {
        val source = java.io.File.createTempFile("deadshot-uri-media-", ".mp4")
        try {
            source.writeBytes(ByteArray(42) { it.toByte() })
            val media = com.deadshot.ai.core.brain.ModelMedia.fromPrivateFile(
                mimeType = "video/mp4",
                file = source,
                sizeBytes = 42L,
                sha256 = "b".repeat(64),
                displayName = "clip.mp4"
            )
            val uri = "https://generativelanguage.googleapis.com/v1beta/files/abc-123"
            val part = buildGeminiMediaContentBlock(
                media,
                GeminiUploadedFileReference("files/abc-123", uri, "video/mp4")
            )

            assertEquals("video", part.getString("type"))
            assertEquals("video/mp4", part.getString("mime_type"))
            assertEquals(uri, part.getString("uri"))
            org.junit.Assert.assertFalse(part.has("data"))
        } finally {
            source.delete()
        }
    }

    @Test
    fun videoContentRequestsStaticFrameAndTranscriptAnalysis() {
        val media = com.deadshot.ai.core.brain.ModelMedia(
            mimeType = "video/mp4",
            bytes = byteArrayOf(1, 2, 3)
        )

        val part = buildGeminiMediaContentBlock(media, null)
        val processing = part.getJSONObject("processing")
        val layers = processing.getJSONArray("content_layers")

        assertEquals("static", processing.getString("type"))
        org.junit.Assert.assertEquals(1.0, processing.getDouble("fps"), 0.0)
        assertEquals("frames", layers.getString(0))
        assertEquals("transcript", layers.getString(1))
    }

    @Test
    fun fileBackedMediaCannotBeSerializedWithoutAnUploadReference() {
        val source = java.io.File.createTempFile("deadshot-missing-uri-", ".pdf")
        try {
            source.writeBytes(ByteArray(10) { it.toByte() })
            val media = com.deadshot.ai.core.brain.ModelMedia.fromPrivateFile(
                mimeType = "application/pdf",
                file = source,
                sizeBytes = 10L,
                sha256 = "c".repeat(64),
                displayName = "report.pdf"
            )
            assertThrows(IllegalStateException::class.java) {
                buildGeminiMediaContentBlock(media, null)
            }
        } finally {
            source.delete()
        }
    }

    @Test
    fun fileBackedMediaRejectsMismatchedMimeAndUntrustedUris() {
        val source = java.io.File.createTempFile("deadshot-mime-check-", ".jpg")
        try {
            source.writeBytes(ByteArray(10) { it.toByte() })
            val media = com.deadshot.ai.core.brain.ModelMedia.fromPrivateFile(
                mimeType = "image/jpeg",
                file = source,
                sizeBytes = 10L,
                sha256 = "d".repeat(64),
                displayName = "image.jpg"
            )
            assertThrows(IllegalArgumentException::class.java) {
                buildGeminiMediaContentBlock(
                    media,
                    GeminiUploadedFileReference(
                        "files/abc-123",
                        "https://generativelanguage.googleapis.com/v1beta/files/abc-123",
                        "image/png"
                    )
                )
            }
            assertThrows(IllegalArgumentException::class.java) {
                buildGeminiMediaContentBlock(
                    media,
                    GeminiUploadedFileReference(
                        "files/abc-123",
                        "https://evil.example/v1beta/files/abc-123",
                        "image/jpeg"
                    )
                )
            }
        } finally {
            source.delete()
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
