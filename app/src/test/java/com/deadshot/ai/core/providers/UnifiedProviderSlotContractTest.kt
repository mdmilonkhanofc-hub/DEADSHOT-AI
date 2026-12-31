package com.deadshot.ai.core.providers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnifiedProviderSlotContractTest {
    @Test
    fun exactlyFiveGeminiSlotsAndOneGroqSlotAreDefined() {
        val gemini = UnifiedProviderConfiguration.GEMINI_SLOTS

        assertEquals(5, gemini.size)
        assertEquals(
            listOf(
                "gemini-slot-01",
                "gemini-slot-02",
                "gemini-slot-03",
                "gemini-slot-04",
                "gemini-slot-05"
            ),
            gemini.map { it.id }
        )
        assertEquals("groq-shared", UnifiedProviderConfiguration.GROQ_ID)
        assertEquals(6, gemini.map { it.id }.plus(UnifiedProviderConfiguration.GROQ_ID).distinct().size)
    }

    @Test
    fun everyDefaultGeminiModelIsInTheReviewedFreeTierAllowlist() {
        UnifiedProviderConfiguration.GEMINI_SLOTS.forEach { slot ->
            assertTrue(
                "Slot " + slot.id + " must not default to a paid/unreviewed model.",
                GeminiFreeTierModelPolicy.isAllowed(slot.defaultModel)
            )
        }
        assertEquals(
            GeminiFreeTierModelPolicy.FLASH_35_LITE,
            UnifiedProviderConfiguration.GEMINI_SLOTS.first().defaultModel
        )
    }

    @Test
    fun duplicateGeminiModelIdsRemainValidAcrossIndependentSlots() {
        val slots = UnifiedProviderConfiguration.GEMINI_SLOTS
        assertEquals(
            "All five keys may independently use the same free model.",
            1,
            slots.map { it.defaultModel }.distinct().size
        )
        assertFalse(GeminiFreeTierModelPolicy.isAllowed("gemini-4-carbon"))
        assertFalse(GeminiFreeTierModelPolicy.isAllowed("gemini-2.5-pro"))
    }

    @Test
    fun noPaidOrLegacyProviderIsPartOfTheSixSlotContract() {
        val ids = UnifiedProviderConfiguration.GEMINI_SLOTS.map { it.id } +
            UnifiedProviderConfiguration.GROQ_ID
        assertFalse(ids.contains("openrouter"))
        assertFalse(ids.contains("openai"))
        assertEquals(6, ids.size)
    }
}
