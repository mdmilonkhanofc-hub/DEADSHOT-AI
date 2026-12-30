package com.deadshot.ai

import com.deadshot.ai.core.device.ScreenOcrModelCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenOcrModelCatalogTest {
    @Test
    fun containsOnlyPinnedBengaliAndEnglishFastLstmModels() {
        assertEquals(listOf("ben", "eng"), ScreenOcrModelCatalog.models.map { it.language })
        assertEquals(listOf("ben.traineddata", "eng.traineddata"), ScreenOcrModelCatalog.models.map { it.fileName })
        assertTrue(ScreenOcrModelCatalog.models.all { it.downloadUrl.contains(ScreenOcrModelCatalog.REVISION) })
    }

    @Test
    fun everyModelHasBoundedSizeAndValidSha256() {
        ScreenOcrModelCatalog.models.forEach { model ->
            assertEquals(64, model.sha256.length)
            assertTrue(model.sha256.all { it in "0123456789abcdef" })
            assertTrue(model.maximumBytes in 1L..6_000_000L)
            assertTrue(model.downloadUrl.startsWith("https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/"))
        }
    }

    @Test
    fun bengaliAndEnglishModelsRemainSmallEnoughForOnDemandInstall() {
        val totalMaximum = ScreenOcrModelCatalog.models.sumOf { it.maximumBytes }
        assertTrue(totalMaximum <= 7_500_000L)
    }
}
