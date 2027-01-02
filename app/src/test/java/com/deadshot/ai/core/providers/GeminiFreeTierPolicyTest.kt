package com.deadshot.ai.core.providers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiFreeTierPolicyTest {

    @Test
    fun allowsOnlyReviewedFreeTierModels() {
        assertTrue(GeminiConfigurationStore.isFreeTierModel("gemini-3.5-flash-lite"))
        assertTrue(GeminiConfigurationStore.isFreeTierModel("gemini-3.1-flash-lite"))
    }

    @Test
    fun rejectsLegacyAndUnreviewedModelIds() {
        assertThrows(IllegalArgumentException::class.java) {
            GeminiConfigurationStore.requireFreeModel("gemini-2.5-flash")
        }
        assertThrows(IllegalArgumentException::class.java) {
            GeminiConfigurationStore.requireFreeModel("gemini-pro")
        }
        assertThrows(IllegalArgumentException::class.java) {
            GeminiConfigurationStore.requireFreeModel("arbitrary-model")
        }
    }

    @Test
    fun quotaErrorDoesNotSuggestKeyRotation() {
        val message = GeminiFreeTierPolicy.errorMessage(429)
        assertTrue(message.contains("shared by the Google Cloud project"))
        assertTrue(message.contains("will not rotate keys"))
    }

    @Test
    fun forbiddenProjectDoesNotSuggestPaidBilling() {
        val message = GeminiFreeTierPolicy.errorMessage(403)
        assertTrue(message.contains("will not suggest enabling paid billing"))
    }

    @Test
    fun paymentRequiredFailsClosed() {
        val message = GeminiFreeTierPolicy.errorMessage(402)
        assertTrue(message.contains("zero-paid-usage mode"))
        assertTrue(message.contains("will not enable billing"))
    }

    @Test
    fun newAuthorizationKeyActivationWindowIsExplained() {
        val message = GeminiFreeTierPolicy.errorMessage(401)
        assertTrue(message.contains("up to one minute"))
        assertTrue(message.contains("No other key"))
    }

    @Test
    fun serverFailuresAreClassifiedWithoutPaidFallback() {
        assertEquals(
            "Google Gemini is temporarily unavailable (HTTP 503). Try this slot again later; no paid fallback will be used.",
            GeminiFreeTierPolicy.errorMessage(503)
        )
    }
}
