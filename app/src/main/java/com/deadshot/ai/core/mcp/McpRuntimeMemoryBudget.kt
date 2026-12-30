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

    fun requireCharacters(characterCount: Long, description: String) {
        require(characterCount >= 0L && characterCount <= maximumBufferedCharacters().toLong()) {
            "$description exceeds the current Android memory budget; no fixed application content limit is configured."
        }
    }
}
