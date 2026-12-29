package com.deadshot.ai.core.motion

import org.junit.Assert.assertEquals
import org.junit.Test

class MotionReducerTest {
    @Test
    fun successIsOnlyAllowedAfterVerificationStarted() {
        val event = MotionEvent("task-1", 3, MotionEventType.VERIFICATION_PASSED)
        assertEquals(MotionState.EXECUTING, MotionReducer.reduce(MotionState.EXECUTING, event))
        assertEquals(MotionState.VERIFIED, MotionReducer.reduce(MotionState.VERIFYING, event))
    }
}
