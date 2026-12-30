package com.deadshot.ai.core.brain

import com.deadshot.ai.core.providers.ProviderFailureType
import com.deadshot.ai.core.providers.ProviderRequestException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderFamilyQuotaTest {
    private class FakeProvider(
        override val id: String,
        override val family: ProviderFamily,
        override val supportedGroups: Set<BrainGroup>
    ) : ModelProvider, GroupAwareModelProvider {
        override val supportsPersonalData = true
        override val supportsImages = false
        override val isLocal = false
        override val isReady = true

        override suspend fun generate(request: ModelRequest): Result<ModelResponse> =
            Result.success(ModelResponse("ok", id))
    }

    @Test fun rateLimitedProjectDoesNotBecomeFallbackForAnotherGroupsTask() {
        val gemini1 = FakeProvider(
            "gemini-slot-01",
            ProviderFamily.GEMINI,
            setOf(BrainGroup.GENERAL)
        )
        val gemini2 = FakeProvider(
            "gemini-slot-02",
            ProviderFamily.GEMINI,
            setOf(BrainGroup.REASONING_RESEARCH)
        )
        val groq = FakeProvider(
            "groq-shared",
            ProviderFamily.GROQ,
            BrainGroup.entries.toSet()
        )
        val router = ModelRouter(listOf(gemini1, gemini2, groq))
        val generalRequest = ModelRequest(
            prompt = "general question",
            sensitivity = DataSensitivity.PUBLIC,
            group = BrainGroup.GENERAL
        )

        router.recordFailure(
            gemini1.id,
            ProviderRequestException(
                ProviderFailureType.RATE_LIMITED,
                429,
                "Gemini project quota limited",
                retryAfterMillis = 5_000L
            )
        )

        val generalCandidates = router.candidates(generalRequest)
        assertFalse(generalCandidates.any { it.id == gemini1.id })
        assertFalse(generalCandidates.any { it.id == gemini2.id })
        assertTrue(generalCandidates.any { it.id == groq.id })

        // A separate Group may still use its own independently configured project slot.
        val researchCandidates = router.candidates(
            generalRequest.copy(group = BrainGroup.REASONING_RESEARCH)
        )
        assertTrue(researchCandidates.any { it.id == gemini2.id })
    }
}
