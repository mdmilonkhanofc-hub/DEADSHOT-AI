package com.deadshot.ai.core.providers

/**
 * Response buffering follows current Android heap headroom rather than a fixed
 * application character/byte ceiling. Streaming adapters still emit each chunk immediately.
 */
internal object ProviderResponseMemoryBudget {
    fun maximumBufferedResponseBytes(): Long {
        val runtime = Runtime.getRuntime()
        val usedBytes = runtime.totalMemory() - runtime.freeMemory()
        val headroom = (runtime.maxMemory() - usedBytes).coerceAtLeast(0L)
        // Reserve most of the remaining heap for JSON parsing, UI state and Android itself.
        return (headroom / 6L).coerceAtMost(Int.MAX_VALUE.toLong())
    }
}
