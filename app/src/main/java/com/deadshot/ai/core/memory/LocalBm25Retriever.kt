package com.deadshot.ai.core.memory

import kotlin.math.ln

/** Pure local BM25 ranker for bounded retrieval candidates. No network or model call. */
object LocalBm25Retriever {
    private const val K1 = 1.2
    private const val B = 0.75

    fun <T> rank(
        candidates: List<T>,
        query: String,
        limit: Int = 5,
        textOf: (T) -> String
    ): List<T> {
        if (candidates.isEmpty() || limit <= 0) return emptyList()
        val queryTerms = tokenize(query).toSet()
        if (queryTerms.isEmpty()) return candidates.take(limit)
        val documents = candidates.map { tokenize(textOf(it)) }
        val lengths = documents.map { it.size }
        val averageLength = lengths.average().takeIf { it > 0.0 } ?: 1.0
        val documentFrequency = mutableMapOf<String, Int>()
        documents.forEach { tokens ->
            tokens.toSet().forEach { token ->
                documentFrequency[token] = (documentFrequency[token] ?: 0) + 1
            }
        }
        val totalDocuments = documents.size.toDouble()
        val scores = documents.mapIndexed { index, tokens ->
            if (tokens.isEmpty()) return@mapIndexed 0.0
            val termFrequency = tokens.groupingBy { it }.eachCount()
            queryTerms.sumOf { term ->
                val frequency = termFrequency[term] ?: 0
                if (frequency == 0) return@sumOf 0.0
                val df = (documentFrequency[term] ?: 0).toDouble()
                val idf = ln(1.0 + (totalDocuments - df + 0.5) / (df + 0.5))
                val normalizedLength = 1.0 - B + B * lengths[index] / averageLength
                idf * (frequency * (K1 + 1.0)) /
                    (frequency + K1 * normalizedLength)
            }
        }
        return candidates.indices
            .sortedWith(compareByDescending<Int> { scores[it] }.thenBy { it })
            .take(limit)
            .map(candidates::get)
    }

    private fun tokenize(text: String): List<String> =
        TOKEN.findAll(text.lowercase())
            .map { it.value }
            .filter { it.length > 1 && it !in STOP_WORDS }
            .toList()

    private val TOKEN = Regex("""[\p{L}\p{N}]+""")
    private val STOP_WORDS = setOf(
        "a", "an", "and", "are", "as", "at", "be", "by", "for", "from",
        "in", "is", "it", "of", "on", "or", "that", "the", "this", "to",
        "was", "were", "with", "you", "your", "করা", "এবং", "জন্য", "একটি", "এই"
    )
}
