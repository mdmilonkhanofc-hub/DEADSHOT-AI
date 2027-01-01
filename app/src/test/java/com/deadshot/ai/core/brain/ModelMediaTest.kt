package com.deadshot.ai.core.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ModelMediaTest {
    @Test
    fun mapsSupportedMimeTypesToInteractionsContentBlocks() {
        assertEquals("image", ModelMedia("image/jpeg", byteArrayOf(1)).interactionType)
        assertEquals("document", ModelMedia("application/pdf", byteArrayOf(1)).interactionType)
        assertEquals("audio", ModelMedia("audio/wav", byteArrayOf(1)).interactionType)
        assertEquals("video", ModelMedia("video/mp4", byteArrayOf(1)).interactionType)
    }

    @Test
    fun acceptsDocumentedGeminiAudioAndVideoMimeTypes() {
        listOf(
            "audio/x-aac", "audio/flac", "audio/m4a", "audio/mpga",
            "audio/mp4", "audio/ogg", "audio/pcm", "audio/webm",
            "video/quicktime", "video/mpegs", "image/heif"
        ).forEach { mime ->
            ModelMedia(mime, byteArrayOf(1))
        }
    }

    @Test
    fun fileBackedMediaKeepsTheSourceOnDiskWithoutAnInlineByteArray() {
        val file = java.io.File.createTempFile("deadshot-media-", ".blob")
        try {
            val sha256 = "a".repeat(64)
            val media = ModelMedia.fromPrivateFile(
                mimeType = "video/mp4",
                file = file,
                sizeBytes = 5_000_000_000L,
                sha256 = sha256,
                displayName = "large-video.mp4"
            )

            assertEquals("video", media.interactionType)
            assertEquals(5_000_000_000L, media.sizeBytes)
            assertEquals(0, media.bytes.size)
            assertEquals(file, media.sourceFile)
            assertEquals(sha256, media.sourceSha256)
            assertEquals("large-video.mp4", media.displayName)
            assertEquals(true, media.isFileBacked)
        } finally {
            file.delete()
        }
    }

    @Test
    fun rejectsInvalidFileBackedMediaMetadata() {
        val file = java.io.File.createTempFile("deadshot-media-", ".blob")
        try {
            assertThrows(IllegalArgumentException::class.java) {
                ModelMedia.fromPrivateFile(
                    mimeType = "application/pdf",
                    file = file,
                    sizeBytes = 0L,
                    sha256 = "a".repeat(64),
                    displayName = "empty.pdf"
                )
            }
            assertThrows(IllegalArgumentException::class.java) {
                ModelMedia.fromPrivateFile(
                    mimeType = "application/pdf",
                    file = file,
                    sizeBytes = 10L,
                    sha256 = "not-a-sha",
                    displayName = "unsafe.pdf"
                )
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun rejectsUnknownMediaTypesBeforeProviderRouting() {
        assertThrows(IllegalArgumentException::class.java) {
            ModelMedia("application/x-unknown", byteArrayOf(1))
        }
    }

    @Test
    fun rejectsEmptyMediaBytes() {
        assertThrows(IllegalArgumentException::class.java) {
            ModelMedia("image/png", byteArrayOf())
        }
    }
}
