package com.deadshot.ai.core.motion

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class MotionState { IDLE, THINKING, EXECUTING, AWAITING_APPROVAL, VERIFYING, COMPLETED, VERIFIED, FAILED, PAUSED, CANCELLED }
enum class MotionEventType {
    REQUEST_RECEIVED, ACTION_STARTED, ACTION_COMPLETED, APPROVAL_REQUIRED, VERIFICATION_STARTED,
    VERIFICATION_PASSED, FAILED, PAUSED, RESUMED, CANCELLED, RESET
}

data class MotionEvent(
    val taskId: String,
    val sequence: Long,
    val type: MotionEventType,
    val source: String = "execution",
    val progressEvidence: String? = null,
    val speakerId: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val priority: Int = 0
)

object MotionReducer {
    fun reduce(current: MotionState, event: MotionEvent): MotionState = when (event.type) {
        MotionEventType.REQUEST_RECEIVED -> MotionState.THINKING
        MotionEventType.ACTION_STARTED -> MotionState.EXECUTING
        MotionEventType.ACTION_COMPLETED -> MotionState.COMPLETED
        MotionEventType.APPROVAL_REQUIRED -> MotionState.AWAITING_APPROVAL
        MotionEventType.VERIFICATION_STARTED -> MotionState.VERIFYING
        MotionEventType.VERIFICATION_PASSED -> if (current == MotionState.VERIFYING) MotionState.VERIFIED else current
        MotionEventType.FAILED -> MotionState.FAILED
        MotionEventType.PAUSED -> MotionState.PAUSED
        MotionEventType.RESUMED -> if (current == MotionState.PAUSED) MotionState.EXECUTING else current
        MotionEventType.CANCELLED -> MotionState.CANCELLED
        MotionEventType.RESET -> MotionState.IDLE
    }
}

/** Shared event-driven runtime; stale/out-of-order task events are ignored. */
class MotionRuntime {
    private val mutableState = MutableStateFlow(MotionState.IDLE)
    val state: StateFlow<MotionState> = mutableState.asStateFlow()
    private val mutableSource = MutableStateFlow("")
    /** Exact registered skill/motion class associated with the active workflow event. */
    val source: StateFlow<String> = mutableSource.asStateFlow()
    private val lastSequenceByTask = LinkedHashMap<String, Long>()
    private var activeTaskId: String? = null

    /** Number of task sequence records retained; exposed internally for boundedness tests. */
    internal val trackedTaskCount: Int
        get() = synchronized(this) { lastSequenceByTask.size }

    @Synchronized fun dispatch(event: MotionEvent): MotionState {
        if (event.taskId.isBlank() || event.sequence < 0L) return mutableState.value
        if (event.sequence <= (lastSequenceByTask[event.taskId] ?: -1L)) return mutableState.value
        if (activeTaskId != null && activeTaskId != event.taskId && event.type != MotionEventType.REQUEST_RECEIVED) {
            return mutableState.value
        }
        if (event.type == MotionEventType.REQUEST_RECEIVED) activeTaskId = event.taskId
        lastSequenceByTask[event.taskId] = event.sequence
        trimSequenceHistory()
        mutableState.value = MotionReducer.reduce(mutableState.value, event)
        if (event.type == MotionEventType.RESET) {
            mutableSource.value = ""
        } else if (event.source.isNotBlank()) {
            mutableSource.value = event.source
        }
        if (event.type in setOf(MotionEventType.RESET, MotionEventType.CANCELLED, MotionEventType.FAILED, MotionEventType.VERIFICATION_PASSED)) {
            activeTaskId = null
        }
        return mutableState.value
    }
    /** Keep duplicate/out-of-order protection bounded during long-lived app sessions. */
    private fun trimSequenceHistory() {
        while (lastSequenceByTask.size > MAX_TRACKED_TASKS) {
            val oldestInactiveTask = lastSequenceByTask.keys.firstOrNull { it != activeTaskId } ?: break
            lastSequenceByTask.remove(oldestInactiveTask)
        }
    }

    private companion object {
        const val MAX_TRACKED_TASKS = 256
    }

}
