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
}
