package com.deadshot.ai.core.browser

/**
 * Read-only browser operations exposed to automation adapters.
 * Kept separate from the Android WebView controller so policy can be unit-tested on the JVM.
 */
interface BrowserSessionReader {
    suspend fun openAndInspect(rawAddress: String): String
    suspend fun inspectCurrentPage(): String
}
