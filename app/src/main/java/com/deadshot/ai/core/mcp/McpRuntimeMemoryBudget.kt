package com.deadshot.ai.core.mcp

/**
 * Dynamic buffering budget for remote MCP JSON and tool results.
 *
 * The transport cannot hold an arbitrary remote response larger than the Android heap.
 * This derives the temporary buffer ceiling from current runtime headroom instead of
 * imposing a fixed request, result or response character limit.
 */
internal object McpRuntimeMemoryBudget {
    fun maximumBufferedBytes(): Long {
        val runtime = Runtime.getRuntime()
        val usedBytes = runtime.totalMemory() - runtime.freeMemory()
        val remaining = (runtime.maxMemory() - usedBytes).coerceAtLeast(0L)
        // JSON parsing and object materialization can temporarily duplicate the payload.
        return (remaining / 8L).coerceAtMost(Int.MAX_VALUE.toLong())
    }

    fun maximumBufferedCharacters(): Int =
        (maximumBufferedBytes() / 2L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

    fun requireBytes(byteCount: Long, description: String) {
        require(byteCount >= 0L && byteCount <= maximumBufferedBytes()) {
            "$description exceeds current Android memory headroom; no fixed application content limit is configured."
        }
    }

    fun requireCharacters(characterCount: Long, description: String) {
        val bytes = if (characterCount > Long.MAX_VALUE / 2L) Long.MAX_VALUE else characterCount * 2L
        requireBytes(bytes, description)
    }
}
