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
