package com.deadshot.ai.core.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelRouterTest {
    private open class StubProvider(
        override val id: String,
        override val isLocal: Boolean,
        override val isReady: Boolean = true,
        override val supportsPersonalData: Boolean = false,
        override val supportsImages: Boolean = false,
        override val endpointOrigin: String? = null
    ) : ModelProvider {
        override suspend fun generate(request: ModelRequest): Result<ModelResponse> =
            Result.failure(UnsupportedOperationException("No inference in router unit tests."))
    }

    private class GroupProvider(
        id: String,
        group: BrainGroup,
        private val providerPurpose: ProviderPurpose = ProviderPurpose.PRIMARY,
        isLocal: Boolean = false,
        isReady: Boolean = true,
        supportsPersonalData: Boolean = false,
        supportsImages: Boolean = false,
        priority: Int = 10
    ) : StubProvider(id, isLocal, isReady, supportsPersonalData, supportsImages),
        GroupAwareModelProvider {
        override val supportedGroups: Set<BrainGroup> = setOf(group)
        override val purpose: ProviderPurpose = providerPurpose
        override val routingPriority: Int = priority
    }

    @Test fun confidentialDataIsNeverRoutedToCloudEvenWhenPersonalSharingIsEnabled() {
        val cloud = StubProvider("gemini-slot-01", isLocal = false, supportsPersonalData = true)
        val result = ModelRouter(listOf(cloud)).route(
            ModelRequest(
                prompt = "confidential prompt",
                sensitivity = DataSensitivity.CONFIDENTIAL,
                providerMode = ProviderMode.CLOUD_ONLY
            )
        )
        assertTrue(result is ModelRouteResult.Unavailable)
    }

    @Test fun personalCloudDataIsBlockedWithoutProviderSpecificOwnerConsent() {
        val cloud = StubProvider("gemini-slot-01", isLocal = false, supportsPersonalData = false)
        val result = ModelRouter(listOf(cloud)).route(
            ModelRequest(
                prompt = "personal prompt",
                sensitivity = DataSensitivity.PERSONAL,
                providerMode = ProviderMode.CLOUD_ONLY
            )
        )
        assertTrue(result is ModelRouteResult.Unavailable)
        assertTrue((result as ModelRouteResult.Unavailable).reason.contains("personal-data sharing"))
    }

    @Test fun personalCloudDataIsAvailableAfterProviderSpecificOwnerConsent() {
        val cloud = StubProvider("gemini-slot-01", isLocal = false, supportsPersonalData = true)
        val result = ModelRouter(listOf(cloud)).route(
            ModelRequest(
                prompt = "personal prompt",
                sensitivity = DataSensitivity.PERSONAL,
                providerMode = ProviderMode.CLOUD_ONLY
            )
        )
        assertTrue(result is ModelRouteResult.Available)
        assertEquals("gemini-slot-01", (result as ModelRouteResult.Available).provider.id)
    }

    @Test fun automaticRoutingKeepsPersonalDataOnDeviceUntilCloudConsentIsGranted() {
        val local = StubProvider("local-qwen", isLocal = true, supportsPersonalData = true)
        val cloud = StubProvider("gemini-slot-01", isLocal = false, supportsPersonalData = false)
        val candidates = ModelRouter(listOf(local, cloud)).candidates(
            ModelRequest(
                prompt = "personal prompt",
                sensitivity = DataSensitivity.PERSONAL,
                providerMode = ProviderMode.AUTO
            )
        )
        assertEquals(listOf("local-qwen"), candidates.map { it.id })
    }

    @Test fun confidentialDataCanUseReadyLocalModelButNeverCloud() {
        val local = StubProvider("local-qwen", isLocal = true)
        val cloud = StubProvider("gemini-slot-01", isLocal = false, supportsPersonalData = true)
        val candidates = ModelRouter(listOf(cloud, local)).candidates(
            ModelRequest(
                prompt = "confidential prompt",
                sensitivity = DataSensitivity.CONFIDENTIAL,
                providerMode = ProviderMode.AUTO
            )
        )
        assertEquals(listOf("local-qwen"), candidates.map { it.id })
    }

    @Test fun autoRoutePrefersEligibleOnlineProviderOverReadyLocalModel() {
        val local = StubProvider("local-qwen", isLocal = true, supportsPersonalData = true)
        val cloud = StubProvider("gemini-slot-01", isLocal = false, supportsPersonalData = true)
        val candidates = ModelRouter(listOf(local, cloud)).candidates(
            ModelRequest(
                prompt = "public prompt",
                sensitivity = DataSensitivity.PUBLIC,
                providerMode = ProviderMode.AUTO,
                group = BrainGroup.GENERAL
            )
        )

        assertEquals(listOf("gemini-slot-01", "local-qwen"), candidates.map { it.id })
    }

    @Test fun groupRoutingDoesNotLeakPrimaryRequestsIntoOtherGeminiSlots() {
        val general = GroupProvider("gemini-slot-01", BrainGroup.GENERAL)
        val engineering = GroupProvider("gemini-slot-04", BrainGroup.ENGINEERING)
        val groq = object : StubProvider("groq-shared", isLocal = false) ,
            GroupAwareModelProvider {
            override val supportedGroups = BrainGroup.entries.toSet()
            override val routingPriority = 30
        }
        val candidates = ModelRouter(listOf(general, engineering, groq)).candidates(
            ModelRequest(
                prompt = "Build Android app",
                sensitivity = DataSensitivity.PUBLIC,
                group = BrainGroup.ENGINEERING
            )
        )

        assertEquals(listOf("gemini-slot-04", "groq-shared"), candidates.map { it.id })
    }

    @Test fun researchFallsBackToGeneralProviderOnlyWhenDedicatedResearchLaneIsUnavailable() {
        val general = GroupProvider("gemini-slot-01", BrainGroup.GENERAL)
        val research = GroupProvider("gemini-slot-02", BrainGroup.REASONING_RESEARCH)
        val request = ModelRequest(
            prompt = "Find the latest public release notes",
            sensitivity = DataSensitivity.PUBLIC,
            group = BrainGroup.REASONING_RESEARCH
        )

        assertEquals(
            listOf("gemini-slot-02", "gemini-slot-01"),
            ModelRouter(listOf(general, research)).candidates(request).map { it.id }
        )
        assertEquals(
            listOf("gemini-slot-01"),
            ModelRouter(listOf(general)).candidates(request).map { it.id }
        )
    }

    @Test fun explicitProviderOriginAllowlistFiltersCloudRoutes() {
        val gemini = StubProvider(
            "gemini-slot-01", isLocal = false,
            endpointOrigin = "generativelanguage.googleapis.com"
        )
        val groq = StubProvider(
            "groq-shared", isLocal = false,
            endpointOrigin = "api.groq.com"
        )
        val openRouter = StubProvider(
            "openrouter", isLocal = false,
            endpointOrigin = "openrouter.ai"
        )
        val candidates = ModelRouter(listOf(gemini, groq, openRouter)).candidates(
            ModelRequest(
                prompt = "Scoped provider request",
                sensitivity = DataSensitivity.PUBLIC,
                providerMode = ProviderMode.CLOUD_ONLY,
                allowedProviderOrigins = setOf("openrouter.ai")
            )
        )

        assertEquals(listOf("openrouter"), candidates.map { it.id })
    }

    @Test fun unknownProviderOriginIsNeverAllowedByAnExplicitOriginScope() {
        val unknown = StubProvider("custom-cloud", isLocal = false)
        val router = ModelRouter(listOf(unknown))
        val result = router.route(
            ModelRequest(
                prompt = "Scoped request",
                providerMode = ProviderMode.CLOUD_ONLY,
                allowedProviderOrigins = setOf("api.groq.com")
            )
        )

        assertTrue(result is ModelRouteResult.Unavailable)
    }

    @Test fun localFallbackRemainsAvailableWhenOnlyCloudOriginsAreRestricted() {
        val local = StubProvider("local-qwen", isLocal = true)
        val unlistedCloud = StubProvider(
            "gemini-slot-01", isLocal = false,
            endpointOrigin = "generativelanguage.googleapis.com"
        )
        val candidates = ModelRouter(listOf(unlistedCloud, local)).candidates(
            ModelRequest(
                prompt = "Use the task-approved provider or local inference",
                providerMode = ProviderMode.AUTO,
                allowedProviderOrigins = setOf("api.groq.com")
            )
        )

        assertEquals(listOf("local-qwen"), candidates.map { it.id })
    }

    @Test fun imagePayloadAboveFormerTwoMiBCapIsAdmittedWhenHeapAllows() {
        val payload = ByteArray(2 * 1024 * 1024 + 1) { (it % 251).toByte() }
        val image = ModelImage("image/jpeg", payload)

        assertEquals(payload.size, image.bytes.size)
    }

    @Test fun independentReviewSlotIsNeverARegularPrimaryCandidate() {
        val primary = GroupProvider("gemini-slot-02", BrainGroup.REASONING_RESEARCH)
        val reviewer = GroupProvider(
            "gemini-slot-03",
            BrainGroup.REASONING_RESEARCH,
            providerPurpose = ProviderPurpose.INDEPENDENT_REVIEW,
            priority = 80
        )
        val router = ModelRouter(listOf(primary, reviewer))
        val request = ModelRequest(
            prompt = "Review research claims",
            sensitivity = DataSensitivity.PUBLIC,
            group = BrainGroup.REASONING_RESEARCH
        )

        assertEquals(listOf("gemini-slot-02"), router.candidates(request).map { it.id })
        val reviewRequest = request.copy(purpose = ProviderPurpose.INDEPENDENT_REVIEW)
        assertEquals("gemini-slot-03", router.candidates(reviewRequest).single().id)
        assertEquals(
            "gemini-slot-03",
            router.providerFor(reviewRequest, "gemini-slot-03")?.id
        )
    }

    @Test fun independentReviewRejectsProvidersWithoutExplicitReviewAssignment() {
        val generic = StubProvider("generic-cloud", isLocal = false)
        val router = ModelRouter(listOf(generic))
        val reviewRequest = ModelRequest(
            prompt = "Review the primary answer",
            sensitivity = DataSensitivity.PUBLIC,
            group = BrainGroup.REASONING_RESEARCH,
            purpose = ProviderPurpose.INDEPENDENT_REVIEW
        )

        assertTrue(router.candidates(reviewRequest).isEmpty())
        val unavailable = router.route(reviewRequest) as ModelRouteResult.Unavailable
        assertTrue(unavailable.reason.contains("independently assigned review provider"))
    }

    @Test fun imageRequestsRequireAnImageCapablePermittedProvider() {
        val textOnly = StubProvider("groq-shared", isLocal = false, supportsImages = false)
        val vision = GroupProvider(
            "gemini-slot-05",
            BrainGroup.MULTIMODAL_CREATIVE,
            supportsImages = true
        )
        val router = ModelRouter(listOf(textOnly, vision))
        val result = router.candidates(
            ModelRequest(
                prompt = "Describe the image",
                image = ModelImage("image/jpeg", byteArrayOf(1, 2, 3)),
                sensitivity = DataSensitivity.PUBLIC,
                group = BrainGroup.MULTIMODAL_CREATIVE
            )
        )

        assertEquals(listOf("gemini-slot-05"), result.map { it.id })
    }
}
