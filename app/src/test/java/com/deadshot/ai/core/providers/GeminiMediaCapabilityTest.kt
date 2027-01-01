package com.deadshot.ai.core.providers

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiMediaCapabilityTest {
    @Test
    fun onlyReviewedFreeTierModelsReceiveDocumentedMediaTypes() {
        val models = listOf(
            GeminiFreeTierModelPolicy.FLASH_35_LITE,
            GeminiFreeTierModelPolicy.FLASH_31_LITE
        )
        val mimeTypes = listOf(
            "image/jpeg", "image/png", "image/webp", "image/heic", "image/heif",
            "audio/wav", "audio/mp3", "audio/aiff", "audio/aac", "audio/ogg", "audio/flac",
            "video/mp4", "video/mpeg", "video/mov", "video/avi", "video/x-flv",
            "video/mpg", "video/webm", "video/wmv", "video/3gpp",
            "application/pdf"
        )
        models.forEach { model ->
            mimeTypes.forEach { mime ->
                assertTrue("$model should support $mime", isGeminiMediaMimeSupported(model, mime))
            }
        }
    }

    @Test
    fun unknownPaidAndUnreviewedModelsRemainTextOnly() {
        listOf(
            "gemini-3.8-flash", "gemini-4-carbon", "gemini-3.5-flash",
            "custom-model", ""
        ).forEach { model ->
            assertFalse(model, isGeminiMediaMimeSupported(model, "image/jpeg"))
            assertFalse(model, isGeminiMediaMimeSupported(model, "audio/wav"))
            assertFalse(model, isGeminiMediaMimeSupported(model, "video/mp4"))
            assertFalse(model, isGeminiMediaMimeSupported(model, "application/pdf"))
        }
    }

    @Test
    fun aliasesAndOfficePackagesAreNotMistakenForSupportedRawMedia() {
        listOf(
            "audio/x-aac", "audio/m4a", "audio/mpga", "audio/mp4",
            "audio/pcm", "audio/webm", "video/quicktime", "video/mpegs",
            "video/mpegps",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        ).forEach { mime ->
            assertFalse(mime, isGeminiMediaMimeSupported(GeminiFreeTierModelPolicy.FLASH_35_LITE, mime))
        }
    }
}
