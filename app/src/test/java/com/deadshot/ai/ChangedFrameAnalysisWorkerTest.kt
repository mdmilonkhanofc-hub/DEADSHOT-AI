package com.deadshot.ai

import com.deadshot.ai.core.device.ChangedFrameAnalysisWorker
import com.deadshot.ai.core.device.LocalScreenOcrResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections

class ChangedFrameAnalysisWorkerTest {
    @Test
    fun replacesOlderPendingFramesAndWipesConsumedBuffers() = runBlocking {
        val firstStarted = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        val completed = CompletableDeferred<Unit>()
        val processed = Collections.synchronizedList(mutableListOf<Int>())
        val first = byteArrayOf(1, 9)
        val obsolete = byteArrayOf(2, 9)
        val latest = byteArrayOf(3, 9)

        val worker = ChangedFrameAnalysisWorker(
            recognize = { bytes ->
                val id = bytes[0].toInt()
                if (id == 1) {
                    firstStarted.complete(Unit)
                    releaseFirst.await()
                }
                processed += id
                LocalScreenOcrResult("frame-$id", 90, "eng")
            },
            isSessionActive = { true },
            onResult = { _, _ -> if (processed.size >= 2) completed.complete(Unit) },
            onError = { _, message -> error(message) },
            dispatcher = Dispatchers.Unconfined
        )

        try {
            worker.submit(first, 1L)
            withTimeout(2_000L) { firstStarted.await() }
            worker.submit(obsolete, 2L)
            worker.submit(latest, 3L)
            assertTrue(obsolete.all { it == 0.toByte() })

            releaseFirst.complete(Unit)
            withTimeout(2_000L) { completed.await() }
            assertEquals(listOf(1, 3), processed.toList())
            assertTrue(first.all { it == 0.toByte() })
            assertTrue(latest.all { it == 0.toByte() })
        } finally {
            worker.close()
        }
    }

    @Test
    fun inactiveSessionRejectsAndWipesIncomingFrame() {
        val frame = byteArrayOf(7, 8)
        val worker = ChangedFrameAnalysisWorker(
            recognize = { error("Inactive frame must not be processed.") },
            isSessionActive = { false },
            onResult = { _, _ -> error("No result expected.") },
            onError = { _, _ -> error("No error expected.") }
        )
        worker.submit(frame, 1L)
        assertTrue(frame.all { it == 0.toByte() })
        worker.close()
    }
}
