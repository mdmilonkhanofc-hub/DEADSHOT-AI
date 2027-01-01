package com.deadshot.ai.core.providers

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiMediaCapabilityTest {
    @Test
    fun multimodalSlotAcceptsOnlyReviewedInputModalities() {
        val images = listOf("image/jpeg", "image/png", "image/webp", "image/heic", "image/heif")
        val audio = listOf("audio/wav", "audio/mpeg", "audio/mp3", "audio/aac", "audio/x-aac", "audio/flac", "audio/ogg", "audio/mp4", "audio/m4a", "audio/mpga")
        val video = listOf("video/mp4", "video/mpeg", "video/mpegs", "video/mpg", "video/mov", "video/quicktime", "video/avi", "video/x-flv", "video/webm", "video/wmv", "video/3gpp", "video/mpegps")

        images.forEach { mime ->
            assertTrue(mime, isGeminiMediaMimeSupported(mime, multimodalEnabled = true, imagesEnabled = true))
        }
        audio.forEach { mime ->
            assertTrue(mime, isGeminiMediaMimeSupported(mime, multimodalEnabled = true, imagesEnabled = false))
        }
        video.forEach { mime ->
            assertTrue(mime, isGeminiMediaMimeSupported(mime, multimodalEnabled = true, imagesEnabled = false))
        }
        assertTrue(isGeminiMediaMimeSupported("application/pdf", multimodalEnabled = true, imagesEnabled = false))
    }

    @Test
    fun nonMultimodalSlotsAndUnreviewedMimeTypesAreRejected() {
        assertFalse(isGeminiMediaMimeSupported("image/jpeg", multimodalEnabled = false, imagesEnabled = true))
        assertFalse(isGeminiMediaMimeSupported("audio/wav", multimodalEnabled = false, imagesEnabled = false))
        assertFalse(isGeminiMediaMimeSupported("video/mp4", multimodalEnabled = false, imagesEnabled = false))
        assertFalse(isGeminiMediaMimeSupported("application/pdf", multimodalEnabled = false, imagesEnabled = false))
        assertFalse(isGeminiMediaMimeSupported("application/vnd.openxmlformats-officedocument.wordprocessingml.document", multimodalEnabled = true, imagesEnabled = true))
        assertFalse(isGeminiMediaMimeSupported("application/x-unknown", multimodalEnabled = true, imagesEnabled = true))
    }

    @Test
    fun imageInputRequiresImagePermissionEvenWhenOtherMediaAreAllowed() {
        assertFalse(isGeminiMediaMimeSupported("image/png", multimodalEnabled = true, imagesEnabled = false))
        assertTrue(isGeminiMediaMimeSupported("audio/ogg", multimodalEnabled = true, imagesEnabled = false))
    }
}
