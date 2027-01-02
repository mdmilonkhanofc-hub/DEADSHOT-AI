package com.deadshot.ai.core.providers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiModelCatalogTest {
    private fun model(id: String) = GeminiAvailableModel(
        id = id,
        displayName = id,
        inputTokenLimit = 32_000,
        outputTokenLimit = 8_000,
        supportedMethods = setOf("generateContent")
    )

    @Test
    fun freeTierPolicyContainsOnlyReviewedModels() {
        assertTrue(GeminiFreeTierModelPolicy.isAllowed("gemini-3.5-flash-lite"))
        assertTrue(GeminiFreeTierModelPolicy.isAllowed("gemini-3.1-flash-lite"))
        assertFalse(GeminiFreeTierModelPolicy.isAllowed("gemini-2.0-flash"))
        assertFalse(GeminiFreeTierModelPolicy.isAllowed("gemini-pro"))
        assertFalse(GeminiFreeTierModelPolicy.isAllowed("unreviewed-model"))
    }

    @Test
    fun modelDiscoverySelectionPrefersPreviousAllowedSelection() {
        val candidates = listOf(
            model(GeminiFreeTierModelPolicy.FLASH_31_LITE),
            model(GeminiFreeTierModelPolicy.FLASH_35_LITE)
        )
        assertEquals(
            GeminiFreeTierModelPolicy.FLASH_31_LITE,
            GeminiFreeTierModelPolicy.choose(candidates, GeminiFreeTierModelPolicy.FLASH_31_LITE)?.id
        )
    }

    @Test
    fun modelDiscoverySelectionUsesPolicyOrderWhenNoPreviousSelectionExists() {
        val candidates = listOf(
            model(GeminiFreeTierModelPolicy.FLASH_31_LITE),
            model(GeminiFreeTierModelPolicy.FLASH_35_LITE)
        )
        assertEquals(
            GeminiFreeTierModelPolicy.FLASH_35_LITE,
            GeminiFreeTierModelPolicy.choose(candidates)?.id
        )
    }

    @Test
    fun duplicateModelSelectionsAcrossIndependentSlotsAreAllowed() {
        val discovered = listOf(model(GeminiFreeTierModelPolicy.FLASH_35_LITE))
        val firstSlot = GeminiFreeTierModelPolicy.choose(discovered)?.id
        val secondSlot = GeminiFreeTierModelPolicy.choose(discovered)?.id
        assertEquals(firstSlot, secondSlot)
        assertEquals(GeminiFreeTierModelPolicy.FLASH_35_LITE, firstSlot)
    }

    @Test
    fun discoveryDoesNotSelectUnreviewedModels() {
        assertNull(GeminiFreeTierModelPolicy.choose(listOf(model("gemini-2.0-flash"))))
    }
}
