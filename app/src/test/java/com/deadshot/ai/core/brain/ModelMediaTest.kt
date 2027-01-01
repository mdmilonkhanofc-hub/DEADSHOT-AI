package com.deadshot.ai.core.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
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
            "audio/aiff", "audio/aac", "audio/flac", "audio/ogg",
            "video/mpeg", "video/mov", "video/avi", "video/x-flv",
            "video/mpg", "video/webm", "video/wmv", "video/3gpp",
            "image/heif"
        ).forEach { mime ->
            ModelMedia(mime, byteArrayOf(1))
        }
    }

    @Test
    fun fileBackedMediaKeepsTheSourceOnDiskWithoutAnInlineByteArray() {
        val file = java.io.File.createTempFile("deadshot-media-", ".blob")
        try {
            file.writeBytes(ByteArray(1_024) { it.toByte() })
            val sha256 = "a".repeat(64)
            val media = ModelMedia.fromPrivateFile(
                mimeType = "video/mp4",
                file = file,
                sizeBytes = file.length(),
                sha256 = sha256,
                displayName = "large-video.mp4"
            )

            assertEquals("video", media.interactionType)
            assertEquals(1_024L, media.sizeBytes)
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
    fun fileBackedMediaRejectsMissingSourceAndControlCharacters() {
        val missing = java.io.File.createTempFile("deadshot-missing-source-", ".blob")
        val name = missing.absolutePath
        assertTrue(missing.delete())
        assertThrows(IllegalArgumentException::class.java) {
            ModelMedia.fromPrivateFile(
                mimeType = "application/pdf",
                file = java.io.File(name),
                sizeBytes = 1L,
                sha256 = "e".repeat(64),
                displayName = "report.pdf"
            )
        }

        val source = java.io.File.createTempFile("deadshot-control-name-", ".blob")
        try {
            source.writeBytes(byteArrayOf(1))
            assertThrows(IllegalArgumentException::class.java) {
                ModelMedia.fromPrivateFile(
                    mimeType = "application/pdf",
                    file = source,
                    sizeBytes = 1L,
                    sha256 = "f".repeat(64),
                    displayName = "report\n.pdf"
                )
            }
        } finally {
            source.delete()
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
    fun rawOfficePackagesMustBeParsedLocallyBeforeProviderRouting() {
        listOf(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.oasis.opendocument.text",
            "application/vnd.oasis.opendocument.spreadsheet",
            "application/vnd.oasis.opendocument.presentation"
        ).forEach { mime ->
            assertThrows(IllegalArgumentException::class.java) {
                ModelMedia(mime, byteArrayOf(1))
            }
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
