package com.deadshot.ai.core.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SemanticVectorRagTest {
    @Test
    fun cosineSimilarityRanksIdenticalAndOppositeVectorsCorrectly() {
        val identical = VectorMath.cosineSimilarity(
            floatArrayOf(1f, 2f, 3f),
            floatArrayOf(1f, 2f, 3f)
        )
        val opposite = VectorMath.cosineSimilarity(
            floatArrayOf(1f, 0f),
            floatArrayOf(-1f, 0f)
        )
        val orthogonal = VectorMath.cosineSimilarity(
            floatArrayOf(1f, 0f),
            floatArrayOf(0f, 1f)
        )
        assertEquals(1.0, identical, 0.000001)
        assertEquals(-1.0, opposite, 0.000001)
        assertEquals(0.0, orthogonal, 0.000001)
    }

    @Test
    fun embeddingSnapshotRejectsBackendSwitchOrDimensionDriftDuringOneOperation() {
        val local = FakeEmbeddingProvider("local-e5", floatArrayOf(1f, 0f))
        val selected = EmbeddingModelSnapshot.capture(local)
        selected.requireVector(floatArrayOf(0.25f, 0.75f))
        selected.requireCurrent(local)

        val remote = FakeEmbeddingProvider("gemini", floatArrayOf(0f, 1f))
        assertTrue(runCatching { selected.requireCurrent(remote) }.isFailure)
        assertTrue(runCatching { selected.requireVector(floatArrayOf(1f, 0f, 0f)) }.isFailure)
        assertTrue(runCatching { selected.requireVector(floatArrayOf(Float.NaN, 0f)) }.isFailure)
    }

    @Test
    fun localModelRemainsTheReportedBackendWhenRemoteConsentIsOff() {
        val local = FakeEmbeddingProvider("local-e5", floatArrayOf(1f, 0f))
        val remote = FakeEmbeddingProvider("gemini", floatArrayOf(0f, 1f, 0f))
        val provider = LocalFirstTextEmbeddingProvider(
            localProvider = local,
            localAvailable = { false },
            remoteProvider = remote,
            remoteConsentGranted = { false }
        )
        assertEquals("local-e5", provider.modelId)
        assertEquals(local.dimensions, provider.dimensions)
    }

    @Test
    fun zeroMagnitudeVectorsDoNotCreateFalseSimilarity() {
        assertEquals(
            0.0,
            VectorMath.cosineSimilarity(floatArrayOf(0f, 0f), floatArrayOf(1f, 1f)),
            0.0
        )
    }

    @Test
    fun multilingualEmbeddingConfigurationUsesCompactPersistableDimension() {
        assertEquals("gemini-embedding-001", GeminiTextEmbeddingProvider.DEFAULT_MODEL)
        assertTrue(GeminiTextEmbeddingProvider.DEFAULT_DIMENSIONS in 128..3072)
    }

    @Test
    fun localProviderIsPreferredAndNeverSilentlySwitchesToRemote() = kotlinx.coroutines.runBlocking {
        val local = FakeEmbeddingProvider("local-e5", floatArrayOf(1f, 0f))
        val remote = FakeEmbeddingProvider("gemini", floatArrayOf(0f, 1f))
        var localCalls = 0
        var remoteCalls = 0
        val localTracked = object : TextEmbeddingProvider {
            override val modelId = local.modelId
            override val dimensions = local.dimensions
            override suspend fun embed(text: String, task: EmbeddingTask): FloatArray {
                localCalls++
                return local.embed(text, task)
            }
        }
        val remoteTracked = object : TextEmbeddingProvider {
            override val modelId = remote.modelId
            override val dimensions = remote.dimensions
            override suspend fun embed(text: String, task: EmbeddingTask): FloatArray {
                remoteCalls++
                return remote.embed(text, task)
            }
        }
        val provider = LocalFirstTextEmbeddingProvider(
            localProvider = localTracked,
            localAvailable = { true },
            remoteProvider = remoteTracked,
            remoteConsentGranted = { true }
        )

        val result = provider.embed("বাংলা প্রশ্ন", EmbeddingTask.RETRIEVAL_QUERY)
        assertEquals("local-e5", provider.modelId)
        assertEquals(1, localCalls)
        assertEquals(0, remoteCalls)
        assertEquals(1f, result[0], 0.00001f)
    }

    @Test
    fun remoteProviderIsBlockedWithoutExplicitOwnerConsent() = kotlinx.coroutines.runBlocking {
        val local = FakeEmbeddingProvider("local-e5", floatArrayOf(1f, 0f))
        val remote = FakeEmbeddingProvider("gemini", floatArrayOf(0f, 1f))
        val provider = LocalFirstTextEmbeddingProvider(
            localProvider = local,
            localAvailable = { false },
            remoteProvider = remote,
            remoteConsentGranted = { false }
        )
        val failure = runCatching {
            provider.embed("private document excerpt", EmbeddingTask.RETRIEVAL_DOCUMENT)
        }.exceptionOrNull()
        assertTrue(failure is IllegalStateException)
    }

    @Test
    fun remoteProviderIsAvailableOnlyAfterExplicitConsentWhenLocalModelIsAbsent() = kotlinx.coroutines.runBlocking {
        val local = FakeEmbeddingProvider("local-e5", floatArrayOf(1f, 0f))
        val remote = FakeEmbeddingProvider("gemini", floatArrayOf(0f, 1f))
        val provider = LocalFirstTextEmbeddingProvider(
            localProvider = local,
            localAvailable = { false },
            remoteProvider = remote,
            remoteConsentGranted = { true }
        )
        val result = provider.embed("authorized excerpt", EmbeddingTask.RETRIEVAL_DOCUMENT)
        assertEquals("gemini", provider.modelId)
        assertEquals(0f, result[0], 0.00001f)
        assertEquals(1f, result[1], 0.00001f)
    }

    private class FakeEmbeddingProvider(
        override val modelId: String,
        private val vector: FloatArray
    ) : TextEmbeddingProvider {
        override val dimensions: Int get() = vector.size
        override suspend fun embed(text: String, task: EmbeddingTask): FloatArray = vector.copyOf()
    }
}
