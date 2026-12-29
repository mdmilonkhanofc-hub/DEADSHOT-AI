package com.deadshot.ai.core.motion

enum class MotionState {
    IDLE,
    THINKING,
    EXECUTING,
    AWAITING_APPROVAL,
    VERIFYING,
    VERIFIED,
    FAILED,
    PAUSED,
    CANCELLED
}

enum class MotionEventType {
    REQUEST_RECEIVED,
    ACTION_STARTED,
    APPROVAL_REQUIRED,
    VERIFICATION_STARTED,
    VERIFICATION_PASSED,
    FAILED,
    PAUSED,
    RESUMED,
    CANCELLED,
    RESET
}

data class MotionEvent(
    val taskId: String,
    val sequence: Long,
    val type: MotionEventType
)

object MotionReducer {
    fun reduce(current: MotionState, event: MotionEvent): MotionState =
        when (event.type) {
            MotionEventType.REQUEST_RECEIVED -> MotionState.THINKING
            MotionEventType.ACTION_STARTED -> MotionState.EXECUTING
            MotionEventType.APPROVAL_REQUIRED -> MotionState.AWAITING_APPROVAL
            MotionEventType.VERIFICATION_STARTED -> MotionState.VERIFYING
            MotionEventType.VERIFICATION_PASSED ->
                if (current == MotionState.VERIFYING) MotionState.VERIFIED else current
            MotionEventType.FAILED -> MotionState.FAILED
            MotionEventType.PAUSED -> MotionState.PAUSED
            MotionEventType.RESUMED -> MotionState.EXECUTING
            MotionEventType.CANCELLED -> MotionState.CANCELLED
            MotionEventType.RESET -> MotionState.IDLE
        }
}
