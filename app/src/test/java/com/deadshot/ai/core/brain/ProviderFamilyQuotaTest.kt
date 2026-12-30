package com.deadshot.ai.core.brain

import com.deadshot.ai.core.providers.ProviderFailureType
import com.deadshot.ai.core.providers.ProviderRequestException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderFamilyQuotaTest {
    private class FakeProvider(
        override val id: String,
        override val family: ProviderFamily
    ) : ModelProvider, GroupAwareModelProvider {
        override val supportsPersonalData = true
        override val supportsImages = false
        override val isLocal = false
        override val isReady = true
        override val supportedGroups = BrainGroup.entries.toSet()

        override suspend fun generate(request: ModelRequest): Result<ModelResponse> =
            Result.success(ModelResponse("ok", id))
    }

    @Test fun rateLimitBlocksSiblingGeminiSlotsAcrossRequestsUntilCooldownExpires() {
        val gemini1 = FakeProvider("gemini-slot-01", ProviderFamily.GEMINI)
        val gemini2 = FakeProvider("gemini-slot-02", ProviderFamily.GEMINI)
        val groq = FakeProvider("groq-shared", ProviderFamily.GROQ)
        val metrics = ProviderRuntimeMetrics()
        val router = ModelRouter(listOf(gemini1, gemini2, groq), metrics)
        val request = ModelRequest(
            prompt = "general question",
            sensitivity = DataSensitivity.PUBLIC,
            group = BrainGroup.GENERAL
        )

        router.recordFailure(
            "gemini-slot-01",
            ProviderRequestException(
                ProviderFailureType.RATE_LIMITED,
                429,
                "quota limited",
                retryAfterMillis = 5_000L
            )
        )

        val candidates = router.candidates(request)
        assertFalse(candidates.any { it.id == gemini2.id })
        assertTrue(candidates.any { it.id == groq.id })

        // Replacing one slot's credential must not clear the family-wide quota cooldown.
        router.resetProviderSlotHealth(gemini1.id)
        assertFalse(router.candidates(request).any { it.id == gemini2.id })

        // Only the explicit family reset action can clear the block.
        router.resetProviderHealth(gemini1.id)
        assertTrue(router.candidates(request).any { it.id == gemini2.id })
    }

    @Test fun billingQuotaFailureHardBlocksGeminiFamilyUntilExplicitReset() {
        val gemini1 = FakeProvider("gemini-slot-01", ProviderFamily.GEMINI)
        val gemini2 = FakeProvider("gemini-slot-02", ProviderFamily.GEMINI)
        val groq = FakeProvider("groq-shared", ProviderFamily.GROQ)
        val router = ModelRouter(listOf(gemini1, gemini2, groq))
        val request = ModelRequest(
            prompt = "general question",
            sensitivity = DataSensitivity.PUBLIC,
            group = BrainGroup.GENERAL
        )

        router.recordFailure(
            gemini1.id,
            ProviderRequestException(
                ProviderFailureType.BILLING_OR_QUOTA,
                402,
                "billing limit"
            )
        )

        assertFalse(router.candidates(request).any { it.family == ProviderFamily.GEMINI })
        assertTrue(router.candidates(request).any { it.family == ProviderFamily.GROQ })
    }
}
