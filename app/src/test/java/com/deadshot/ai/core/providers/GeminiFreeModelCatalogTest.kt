package com.deadshot.ai.core.providers

import com.deadshot.ai.core.brain.ModelImage
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiFreeModelCatalogTest {
    @Test
    fun onlyVerifiedFreeTierModelsAreSelectable() {
        assertEquals(
            setOf("gemini-helium", "gemini-3.8-flash", "gemini-3.5-flash-lite"),
            GeminiFreeModelCatalog.options.map { it.id }.toSet()
        )
        GeminiFreeModelCatalog.options.forEach { option ->
            assertTrue(GeminiFreeModelCatalog.isFreeModelId(option.id))
        }
    }

    @Test
    fun paidLegacyAndUnknownModelIdsAreRejected() {
        listOf(
            "gemini-4-argon",
            "gemini-4-carbon",
            "gemini-4-neon",
            "gemini-4-hydrogen",
            "gemini-pro-latest",
            "custom-gemini-model"
        ).forEach { modelId ->
            assertFalse(
                "Unexpected Gemini model allowlisted: $modelId",
                GeminiFreeModelCatalog.isFreeModelId(modelId)
            )
        }
    }

    @Test
    fun everyGeminiSlotDefaultIsOnTheFreeTierAllowlist() {
        assertTrue(
            UnifiedProviderConfiguration.GEMINI_SLOTS.all {
                GeminiFreeModelCatalog.isFreeModelId(it.defaultModel)
            }
        )
    }

    @Test
    fun textOnlyInteractionsInputUsesDocumentedStringForm() {
        val input = GeminiInteractionsRequestPolicy.buildInput("ping", null)

        assertTrue(input is String)
        assertEquals("ping", input)
    }

    @Test
    fun multimodalInteractionsInputUsesDirectContentBlocks() {
        val bytes = byteArrayOf(0x01, 0x02, 0x03)
        val input = GeminiInteractionsRequestPolicy.buildInput(
            "Describe this image.",
            ModelImage("image/jpeg", bytes)
        )

        assertTrue(input is JSONArray)
        val blocks = input as JSONArray
        assertEquals(2, blocks.length())
        assertEquals("image", blocks.getJSONObject(0).getString("type"))
        assertEquals("image/jpeg", blocks.getJSONObject(0).getString("mime_type"))
        assertEquals("AQID", blocks.getJSONObject(0).getString("data"))
        assertEquals("text", blocks.getJSONObject(1).getString("type"))
        assertEquals("Describe this image.", blocks.getJSONObject(1).getString("text"))
    }
}
