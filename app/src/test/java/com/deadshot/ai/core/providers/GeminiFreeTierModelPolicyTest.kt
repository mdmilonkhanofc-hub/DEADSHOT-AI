package com.deadshot.ai.core.providers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiFreeTierModelPolicyTest {
    @Test
    fun allowsOnlyReviewedFreeTierModels() {
        assertTrue(GeminiFreeTierModelPolicy.isAllowed("gemini-3.5-flash-lite"))
        assertTrue(GeminiFreeTierModelPolicy.isAllowed("gemini-3.1-flash-lite"))
    }

    @Test
    fun rejectsLegacyAndUnreviewedModelIds() {
        assertThrows(IllegalArgumentException::class.java) {
            GeminiFreeTierModelPolicy.requireAllowedModel("gemini-2.0-flash")
        }
        assertThrows(IllegalArgumentException::class.java) {
            GeminiFreeTierModelPolicy.requireAllowedModel("gemini-pro")
        }
        assertThrows(IllegalArgumentException::class.java) {
            GeminiFreeTierModelPolicy.requireAllowedModel("arbitrary-model")
        }
    }
}
