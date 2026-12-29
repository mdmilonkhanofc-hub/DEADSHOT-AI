package com.deadshot.ai.core.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelRouterTest {
    private class StubProvider(
        override val id: String,
        override val isLocal: Boolean,
        override val isReady: Boolean = true,
        override val supportsPersonalData: Boolean = false
    ) : ModelProvider {
        override suspend fun generate(request: ModelRequest): Result<ModelResponse> =
            Result.failure(UnsupportedOperationException("No inference in router unit tests."))
    }

    @Test fun confidentialCloudRequestIsRejectedWithActualProviderName() {
        val router = ModelRouter(listOf(StubProvider("openrouter-free", isLocal = false)))
        val result = router.route(
            ModelRequest(
                prompt = "private prompt",
                sensitivity = DataSensitivity.CONFIDENTIAL,
                providerMode = ProviderMode.CLOUD_ONLY
            )
        ) as ModelRouteResult.Unavailable

        assertTrue(result.reason.contains("OpenRouter"))
        assertFalse(result.reason.contains("Gemini"))
    }

    @Test fun personalCloudDataRequiresSeparateExplicitProviderConsent() {
        val router = ModelRouter(listOf(StubProvider("openrouter-free", isLocal = false)))
        val result = router.route(
            ModelRequest(
                prompt = "personal prompt",
                sensitivity = DataSensitivity.PERSONAL,
                providerMode = ProviderMode.CLOUD_ONLY
            )
        ) as ModelRouteResult.Unavailable

        assertTrue(result.reason.contains("personal-data transfer"))
        assertTrue(result.reason.contains("OpenRouter"))
    }

    @Test fun personalAutoRouteStaysLocalWhenCloudConsentIsOff() {
        val local = StubProvider("local-qwen", isLocal = true, supportsPersonalData = true)
        val cloud = StubProvider("openrouter-free", isLocal = false, supportsPersonalData = false)
        val candidates = ModelRouter(listOf(local, cloud)).candidates(
            ModelRequest(
                prompt = "personal prompt",
                sensitivity = DataSensitivity.PERSONAL,
                providerMode = ProviderMode.AUTO
            )
        )

        assertEquals(listOf("local-qwen"), candidates.map { it.id })
    }

    @Test fun personalCloudRouteRequiresAndHonoursExplicitConsent() {
        val cloud = StubProvider("openrouter-free", isLocal = false, supportsPersonalData = true)
        val result = ModelRouter(listOf(cloud)).route(
            ModelRequest(
                prompt = "personal prompt",
                sensitivity = DataSensitivity.PERSONAL,
                providerMode = ProviderMode.CLOUD_ONLY
            )
        )

        assertTrue(result is ModelRouteResult.Available)
        assertEquals("openrouter-free", (result as ModelRouteResult.Available).provider.id)
    }

    @Test fun confidentialDataNeverUsesCloudEvenAfterPersonalDataConsent() {
        val cloud = StubProvider("openrouter-free", isLocal = false, supportsPersonalData = true)
        val result = ModelRouter(listOf(cloud)).route(
            ModelRequest(
                prompt = "confidential prompt",
                sensitivity = DataSensitivity.CONFIDENTIAL,
                providerMode = ProviderMode.CLOUD_ONLY
            )
        )

        assertTrue(result is ModelRouteResult.Unavailable)
    }

    @Test fun unavailableCloudProviderMessageNamesTheFreeOnlyIntegration() {
        val cloud = StubProvider("openrouter-free", isLocal = false, isReady = false)
        val result = ModelRouter(listOf(cloud)).route(
            ModelRequest(
                prompt = "public prompt",
                sensitivity = DataSensitivity.PUBLIC,
                providerMode = ProviderMode.CLOUD_ONLY
            )
        ) as ModelRouteResult.Unavailable

        assertTrue(result.reason.contains("OpenRouter free-tier"))
    }
}
