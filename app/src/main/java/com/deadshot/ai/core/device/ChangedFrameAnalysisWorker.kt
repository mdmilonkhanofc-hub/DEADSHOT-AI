package com.deadshot.ai.core.device

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Latest-only worker: one in-flight OCR frame and one replaceable pending frame.
 * Incoming frames replace and wipe the older pending frame. The worker owns all
 * submitted ByteArrays and wipes them on every completion/cancellation path.
 */
class ChangedFrameAnalysisWorker(
    private val recognize: suspend (ByteArray) -> LocalScreenOcrResult,
    private val isSessionActive: () -> Boolean,
    private val onResult: suspend (capturedAtEpochMillis: Long, result: LocalScreenOcrResult) -> Unit,
    private val onError: (capturedAtEpochMillis: Long, message: String) -> Unit,
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val minimumIntervalMillis: () -> Long = { DEFAULT_MIN_OCR_INTERVAL_MS },
    private val shouldProcessFrame: () -> Boolean = { true },
    private val onDeferred: (capturedAtEpochMillis: Long, reason: String) -> Unit = { _, _ -> }
) : AutoCloseable {
    private data class PendingFrame(val bytes: ByteArray, val capturedAtEpochMillis: Long)

    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val lock = Any()
    private var pending: PendingFrame? = null
    private var worker: Job? = null
    private var closed = false
    private var lastProcessedAtNanos = 0L

    /** Takes ownership of frameBytes. */
    fun submit(frameBytes: ByteArray, capturedAtEpochMillis: Long) {
        if (frameBytes.isEmpty() || frameBytes.size > MAX_FRAME_BYTES || !isSessionActive()) {
            frameBytes.fill(0)
            return
        }
        synchronized(lock) {
            if (closed) {
                frameBytes.fill(0)
                return
            }
            pending?.bytes?.fill(0)
            pending = PendingFrame(frameBytes, capturedAtEpochMillis)
            if (worker?.isActive != true) worker = scope.launch { drain() }
        }
    }

    private suspend fun drain() {
        while (true) {
            val waitNanos = synchronized(lock) {
                if (lastProcessedAtNanos == 0L) 0L
                else {
                    val intervalNanos = minimumIntervalMillis().coerceIn(0L, MAX_OCR_INTERVAL_MS) * 1_000_000L
                    (intervalNanos - (System.nanoTime() - lastProcessedAtNanos)).coerceAtLeast(0L)
                }
            }
            if (waitNanos > 0L) delay(waitNanos / 1_000_000L)

            val next = synchronized(lock) {
                val value = pending
                pending = null
                if (value == null) worker = null
                value
            } ?: return

            try {
                if (isSessionActive()) {
                    if (shouldProcessFrame()) {
                        val result = recognize(next.bytes)
                        if (isSessionActive()) onResult(next.capturedAtEpochMillis, result)
                    } else {
                        onDeferred(
                            next.capturedAtEpochMillis,
                            "Screen frame change was detected, but heavy OCR was deferred to protect device RAM/thermal headroom. Detection remains active."
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (isSessionActive()) {
                    onError(next.capturedAtEpochMillis, (error.message ?: "Changed-frame OCR failed.").take(MAX_ERROR_CHARS))
                }
            } finally {
                lastProcessedAtNanos = System.nanoTime()
                next.bytes.fill(0)
            }
        }
    }

    fun clearPending() {
        synchronized(lock) {
            pending?.bytes?.fill(0)
            pending = null
        }
    }

    suspend fun closeAndJoin() {
        val active = synchronized(lock) {
            closed = true
            pending?.bytes?.fill(0)
            pending = null
            worker.also { worker = null }
        }
        active?.cancelAndJoin()
        scope.cancel()
    }

    override fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            pending?.bytes?.fill(0)
            pending = null
            worker?.cancel()
            worker = null
        }
        scope.cancel()
    }

    private companion object {
        const val MAX_FRAME_BYTES = 2 * 1024 * 1024
        const val DEFAULT_MIN_OCR_INTERVAL_MS = 750L
        const val MAX_OCR_INTERVAL_MS = 30_000L
        const val MAX_ERROR_CHARS = 180
    }
}
