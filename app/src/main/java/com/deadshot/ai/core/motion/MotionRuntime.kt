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
    private val lastSequenceByTask = mutableMapOf<String, Long>()
    private var activeTaskId: String? = null

    @Synchronized fun dispatch(event: MotionEvent): MotionState {
        if (event.taskId.isBlank() || event.sequence < 0L) return mutableState.value
        if (event.sequence <= (lastSequenceByTask[event.taskId] ?: -1L)) return mutableState.value
        if (activeTaskId != null && activeTaskId != event.taskId && event.type != MotionEventType.REQUEST_RECEIVED) {
            return mutableState.value
        }
        if (event.type == MotionEventType.REQUEST_RECEIVED) activeTaskId = event.taskId
        lastSequenceByTask[event.taskId] = event.sequence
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
}
