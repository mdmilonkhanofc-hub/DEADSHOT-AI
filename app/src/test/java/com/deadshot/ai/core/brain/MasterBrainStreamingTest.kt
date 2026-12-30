package com.deadshot.ai.core.brain

import com.deadshot.ai.core.network.ConnectivityState
import com.deadshot.ai.core.providers.ProviderFailureType
import com.deadshot.ai.core.providers.ProviderRequestException
import com.deadshot.ai.core.providers.StreamingModelProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MasterBrainStreamingTest {
    private class FakeStreamingProvider(
        override val id: String,
        private val chunks: List<String>,
        private val failAfterFirstChunk: Boolean = false,
        override val family: ProviderFamily = ProviderFamily.GEMINI,
        private val failureBeforeChunks: Exception? = null
    ) : ModelProvider, GroupAwareModelProvider, StreamingModelProvider {
        override val supportsPersonalData = true
        override val supportedGroups = BrainGroup.entries.toSet()
        override val isLocal = false
        override val isReady = true
        val generateCalls = java.util.concurrent.atomic.AtomicInteger(0)

        override suspend fun generate(request: ModelRequest): Result<ModelResponse> {
            generateCalls.incrementAndGet()
            return Result.success(ModelResponse(chunks.joinToString(""), id))
        }

        override suspend fun generateStream(
            request: ModelRequest,
            onText: suspend (String) -> Unit
        ): Result<ModelResponse> {
            generateCalls.incrementAndGet()
            failureBeforeChunks?.let { return Result.failure(it) }
            val emitted = StringBuilder()
            chunks.forEachIndexed { index, chunk ->
                emitted.append(chunk)
                onText(chunk)
                if (failAfterFirstChunk && index == 0) {
                    return Result.failure(IllegalStateException("stream interrupted"))
                }
            }
            return Result.success(ModelResponse(emitted.toString(), id))
        }
    }

    @Test fun generateStreamEmitsIncrementalChunksAndReturnsCompleteResponse() = runBlocking {
        val provider = FakeStreamingProvider("gemini-slot-01", listOf("বাংলা ", "উত্তর"))
        val brain = MasterBrain(
            modelRouter = ModelRouter(listOf(provider)),
            connectivity = { ConnectivityState.ONLINE_READY }
        )
        val chunks = mutableListOf<String>()

        val result = brain.generateStream(
            ModelRequest("একটি সাধারণ প্রশ্ন", sensitivity = DataSensitivity.PUBLIC)
        ) { chunks.add(it) }

        assertTrue(result.isSuccess)
        assertEquals(listOf("বাংলা ", "উত্তর"), chunks)
        assertEquals("বাংলা উত্তর", result.getOrThrow().text)
        assertEquals("gemini-slot-01", result.getOrThrow().providerId)
    }

    @Test fun geminiRateLimitSkipsSiblingKeysButCanUseGroq() = runBlocking {
        val limitedGemini = FakeStreamingProvider(
            "gemini-slot-01",
            emptyList(),
            failureBeforeChunks = ProviderRequestException(
                ProviderFailureType.RATE_LIMITED, 429, "Gemini rate limit"
            )
        )
        val siblingGemini = FakeStreamingProvider("gemini-slot-02", listOf("sibling"))
        val groq = FakeStreamingProvider(
            "groq-shared", listOf("groq fallback"), family = ProviderFamily.GROQ
        )
        val brain = MasterBrain(
            modelRouter = ModelRouter(listOf(limitedGemini, siblingGemini, groq)),
            connectivity = { ConnectivityState.ONLINE_READY }
        )
        val chunks = mutableListOf<String>()

        val result = brain.generateStream(
            ModelRequest("একটি সাধারণ প্রশ্ন", sensitivity = DataSensitivity.PUBLIC)
        ) { chunks.add(it) }

        assertTrue(result.isSuccess)
        assertEquals("groq fallback", result.getOrThrow().text)
        assertEquals(listOf("groq fallback"), chunks)
        assertEquals(0, siblingGemini.generateCalls.get())
        assertEquals(1, groq.generateCalls.get())
    }

    @Test fun invalidCredentialIsIsolatedToItsGeminiSlot() = runBlocking {
        val invalidGemini = FakeStreamingProvider(
            "gemini-slot-01",
            emptyList(),
            failureBeforeChunks = ProviderRequestException(
                ProviderFailureType.INVALID_CREDENTIAL, 401, "Invalid key"
            )
        )
        val otherGemini = FakeStreamingProvider("gemini-slot-02", listOf("other slot"))
        val brain = MasterBrain(
            modelRouter = ModelRouter(listOf(invalidGemini, otherGemini)),
            connectivity = { ConnectivityState.ONLINE_READY }
        )
        val chunks = mutableListOf<String>()

        val result = brain.generateStream(
            ModelRequest("একটি সাধারণ প্রশ্ন", sensitivity = DataSensitivity.PUBLIC)
        ) { chunks.add(it) }

        assertTrue(result.isSuccess)
        assertEquals("other slot", result.getOrThrow().text)
        assertEquals(1, otherGemini.generateCalls.get())
    }

    @Test fun streamFailureAfterVisibleTextDoesNotAppendASecondProviderAnswer() = runBlocking {
        val first = FakeStreamingProvider(
            "gemini-slot-01",
            listOf("partial answer"),
            failAfterFirstChunk = true
        )
        val second = FakeStreamingProvider("groq-shared", listOf("different answer"))
        val brain = MasterBrain(
            modelRouter = ModelRouter(listOf(first, second)),
            connectivity = { ConnectivityState.ONLINE_READY }
        )
        val chunks = mutableListOf<String>()

        val result = brain.generateStream(
            ModelRequest("একটি সাধারণ প্রশ্ন", sensitivity = DataSensitivity.PUBLIC)
        ) { chunks.add(it) }

        assertFalse(result.isSuccess)
        assertEquals(listOf("partial answer"), chunks)
        assertEquals(1, first.generateCalls.get())
        assertEquals(0, second.generateCalls.get())
    }
}
