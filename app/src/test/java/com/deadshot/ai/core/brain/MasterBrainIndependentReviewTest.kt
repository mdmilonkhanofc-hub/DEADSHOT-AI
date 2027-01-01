package com.deadshot.ai.core.brain

import com.deadshot.ai.core.network.ConnectivityState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MasterBrainIndependentReviewTest {
    private class FakeGemini(
        override val id: String,
        override val purpose: ProviderPurpose,
        private val answer: String
    ) : ModelProvider, GroupAwareModelProvider {
        override val family = ProviderFamily.GEMINI
        override val supportsPersonalData = false
        override val supportsImages = false
        override val isLocal = false
        override val isReady = true
        override val supportedGroups = setOf(BrainGroup.REASONING_RESEARCH)
        override val routingPriority = if (purpose == ProviderPurpose.PRIMARY) 10 else 80

        override suspend fun generate(request: ModelRequest): Result<ModelResponse> =
            Result.success(ModelResponse(answer, id, inputTokens = 10, outputTokens = 5))
    }

    @Test fun independentReviewUsesDedicatedGroupTwoProvider() = kotlinx.coroutines.runBlocking {
        val primary = FakeGemini(
            "gemini-slot-02",
            ProviderPurpose.PRIMARY,
            "Primary research answer"
        )
        val reviewer = FakeGemini(
            "gemini-slot-03",
            ProviderPurpose.INDEPENDENT_REVIEW,
            "Review: two claims need current sources."
        )
        val brain = MasterBrain(
            modelRouter = ModelRouter(listOf(primary, reviewer)),
            connectivity = { ConnectivityState.ONLINE_READY }
        )

        val result = brain.generateWithIndependentReview(
            ModelRequest(
                prompt = "Research the subject and identify key claims.",
                sensitivity = DataSensitivity.PUBLIC
            )
        ).getOrThrow()

        assertEquals("gemini-slot-02", result.primary.providerId)
        assertNotNull(result.review)
        assertEquals("gemini-slot-03", result.review?.providerId)
        assertNull(result.reviewFailureReason)
    }

    @Test fun independentReviewRejectsAudioAndVideoAttachments() = kotlinx.coroutines.runBlocking {
        val primary = FakeGemini(
            "gemini-slot-02",
            ProviderPurpose.PRIMARY,
            "Primary answer"
        )
        val brain = MasterBrain(
            modelRouter = ModelRouter(listOf(primary)),
            connectivity = { ConnectivityState.ONLINE_READY }
        )

        listOf("audio/wav", "video/mp4", "application/pdf").forEach { mime ->
            val result = brain.generateWithIndependentReview(
                ModelRequest(
                    prompt = "Review this media",
                    sensitivity = DataSensitivity.PUBLIC,
                    media = listOf(ModelMedia(mime, byteArrayOf(1)))
                )
            )
            assertTrue(result.isFailure)
            assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("text-only"))
        }
    }

    @Test fun missingReviewerPreservesPrimaryAnswerAndReportsReviewFailure() = kotlinx.coroutines.runBlocking {
        val primary = FakeGemini(
            "gemini-slot-02",
            ProviderPurpose.PRIMARY,
            "Primary answer remains available."
        )
        val brain = MasterBrain(
            modelRouter = ModelRouter(listOf(primary)),
            connectivity = { ConnectivityState.ONLINE_READY }
        )

        val result = brain.generateWithIndependentReview(
            ModelRequest(
                prompt = "Analyze this public topic.",
                sensitivity = DataSensitivity.PUBLIC
            )
        ).getOrThrow()

        assertEquals("Primary answer remains available.", result.primary.text)
        assertNull(result.review)
        assertTrue(result.reviewFailureReason.orEmpty().contains("review provider"))
    }
}
