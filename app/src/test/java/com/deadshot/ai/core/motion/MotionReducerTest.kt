package com.deadshot.ai.core.motion

import org.junit.Assert.assertEquals
import org.junit.Test

class MotionReducerTest {
    @Test fun successIsOnlyAllowedAfterVerificationStarted() {
        val event = MotionEvent("task-1", 3, MotionEventType.VERIFICATION_PASSED)
        assertEquals(MotionState.EXECUTING, MotionReducer.reduce(MotionState.EXECUTING, event))
        assertEquals(MotionState.VERIFIED, MotionReducer.reduce(MotionState.VERIFYING, event))
    }
    @Test fun runtimeIgnoresStaleEvents() {
        val runtime = MotionRuntime()
        runtime.dispatch(MotionEvent("task-1", 1, MotionEventType.REQUEST_RECEIVED))
        runtime.dispatch(MotionEvent("task-1", 3, MotionEventType.ACTION_STARTED))
        runtime.dispatch(MotionEvent("task-1", 2, MotionEventType.FAILED))
        assertEquals(MotionState.EXECUTING, runtime.state.value)
    }
    @Test fun cancellingTheActiveTaskReleasesTheRuntimeForNextRequest() {
        val runtime = MotionRuntime()
        runtime.dispatch(MotionEvent("task-1", 1, MotionEventType.REQUEST_RECEIVED))
        runtime.dispatch(MotionEvent("task-1", 2, MotionEventType.ACTION_STARTED))
        runtime.dispatch(MotionEvent("task-1", 3, MotionEventType.CANCELLED))
        assertEquals(MotionState.CANCELLED, runtime.state.value)

        runtime.dispatch(MotionEvent("task-2", 1, MotionEventType.REQUEST_RECEIVED))
        assertEquals(MotionState.THINKING, runtime.state.value)
    }

    @Test fun anotherTaskCannotOverwriteActiveTask() {
        val runtime = MotionRuntime()
        runtime.dispatch(MotionEvent("task-1", 1, MotionEventType.REQUEST_RECEIVED))
        runtime.dispatch(MotionEvent("task-2", 1, MotionEventType.FAILED))
        assertEquals(MotionState.THINKING, runtime.state.value)
    }
    @Test fun sequenceHistoryRemainsBoundedAcrossLongRunningSessions() {
        val runtime = MotionRuntime()

        repeat(300) { index ->
            val taskId = "task-$index"
            runtime.dispatch(MotionEvent(taskId, 1, MotionEventType.REQUEST_RECEIVED))
            runtime.dispatch(MotionEvent(taskId, 2, MotionEventType.CANCELLED))
        }

        assertEquals(256, runtime.trackedTaskCount)
    }

    @Test fun activeTaskSequenceRecordIsNeverEvictedByNewRequests() {
        val runtime = MotionRuntime()
        repeat(300) { index ->
            runtime.dispatch(MotionEvent("task-$index", 1, MotionEventType.REQUEST_RECEIVED))
        }

        assertEquals(256, runtime.trackedTaskCount)
        assertEquals(MotionState.THINKING, runtime.state.value)
        runtime.dispatch(MotionEvent("task-299", 0, MotionEventType.FAILED))
        assertEquals(MotionState.THINKING, runtime.state.value)
    }

}
