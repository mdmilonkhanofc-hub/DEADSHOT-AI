package com.deadshot.ai.core.device

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * One OCR operation at a time plus a single replaceable pending frame.
 *
 * If frames change faster than OCR can process them, the worker wipes the older
 * queued frame and retains only the newest one. The caller transfers ownership
 * of each submitted byte array; this worker wipes it after processing/discard.
 */
class ChangedFrameAnalysisWorker(
    private val recognize: suspend (ByteArray) -> LocalScreenOcrResult,
    private val isSessionActive: () -> Boolean,
    private val onResult: (capturedAtEpochMillis: Long, result: LocalScreenOcrResult) -> Unit,
    private val onError: (capturedAtEpochMillis: Long, message: String) -> Unit,
    dispatcher: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.IO
) : AutoCloseable {
    private data class PendingFrame(val bytes: ByteArray, val capturedAtEpochMillis: Long)

    private val lock = Any()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private var pending: PendingFrame? = null
    private var worker: Job? = null
    private var generation = 0L
    private var closed = false

    /** Takes ownership of jpegBytes. */
    fun submit(jpegBytes: ByteArray, capturedAtEpochMillis: Long) {
        if (jpegBytes.isEmpty() || !isSessionActive()) {
            jpegBytes.fill(0)
            return
        }
        synchronized(lock) {
            if (closed) {
                jpegBytes.fill(0)
                return
            }
            pending?.bytes?.fill(0)
            pending = PendingFrame(jpegBytes, capturedAtEpochMillis)
            if (worker?.isActive != true) {
                val submittedGeneration = generation
                worker = scope.launch { drain(submittedGeneration) }
            }
        }
    }

    private suspend fun drain(submittedGeneration: Long) {
        while (true) {
            val frame = synchronized(lock) {
                if (closed || generation != submittedGeneration) {
                    null
                } else {
                    val next = pending
                    pending = null
                    if (next == null) worker = null
                    next
                }
            } ?: return

            try {
                if (isSessionActive()) {
                    val result = recognize(frame.bytes)
                    val stillCurrent = synchronized(lock) {
                        !closed && generation == submittedGeneration
                    }
                    if (stillCurrent && isSessionActive()) {
                        onResult(frame.capturedAtEpochMillis, result)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val stillCurrent = synchronized(lock) {
                    !closed && generation == submittedGeneration
                }
                if (stillCurrent && isSessionActive()) {
                    onError(
                        frame.capturedAtEpochMillis,
                        error.message ?: "Changed-frame OCR failed."
                    )
                }
            } finally {
                frame.bytes.fill(0)
            }
        }
    }

    /** Cancel current OCR and wipe both active/pending frame buffers on stop. */
    fun stopAndClear() {
        synchronized(lock) {
            generation += 1L
            pending?.bytes?.fill(0)
            pending = null
            worker?.cancel()
            worker = null
        }
    }

    override fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            generation += 1L
            pending?.bytes?.fill(0)
            pending = null
            worker?.cancel()
            worker = null
        }
        scope.cancel()
    }
}
