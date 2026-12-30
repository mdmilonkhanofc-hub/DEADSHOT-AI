package com.deadshot.ai.core.memory

import org.junit.Assert.assertEquals
import org.junit.Test

class LocalBm25RetrieverTest {
    @Test fun ranksDocumentsByTermFrequencyAndRelevance() {
        val documents = listOf(
            "The weather is sunny and warm today.",
            "Encrypted memory retrieval uses BM25 ranking over local documents.",
            "A memory index stores encrypted notes."
        )
        val result = LocalBm25Retriever.rank(documents, "encrypted memory retrieval ranking", 2) { it }
        assertEquals(documents[1], result.first())
        assertEquals(2, result.size)
    }

    @Test fun supportsBanglaUnicodeTokens() {
        val documents = listOf(
            "আজ আবহাওয়া ভালো",
            "ডেডশট মেমোরি অনুসন্ধান এবং বাংলা তথ্য সংরক্ষণ করে"
        )
        val result = LocalBm25Retriever.rank(documents, "মেমোরি অনুসন্ধান বাংলা", 1) { it }
        assertEquals(documents[1], result.single())
    }

    @Test fun emptyQueryPreservesCandidateOrderAndBounds() {
        val result = LocalBm25Retriever.rank(listOf("a", "b", "c"), "  ", 2) { it }
        assertEquals(listOf("a", "b"), result)
    }
}
