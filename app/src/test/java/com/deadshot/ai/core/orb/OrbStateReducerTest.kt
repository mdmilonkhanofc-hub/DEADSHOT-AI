package com.deadshot.ai.core.orb

import com.deadshot.ai.core.audio.AudioUiMode
import com.deadshot.ai.core.motion.MotionState
import org.junit.Assert.assertEquals
import org.junit.Test

class OrbStateReducerTest {
    private fun state(
        audio: AudioUiMode = AudioUiMode.IDLE,
        motion: MotionState = MotionState.IDLE,
        generating: Boolean = false,
        busy: Boolean = false,
        approval: Boolean = false,
        offline: Boolean = false,
        enabled: Boolean = true
    ) = OrbStateReducer.resolve(OrbStateInput(audio, motion, generating, busy, approval, offline, enabled))

    @Test fun disabledWins() {
        assertEquals(OrbVisualState.DISABLED, state(audio = AudioUiMode.LISTENING, enabled = false))
    }

    @Test fun actualAudioStateOverridesGenericTaskState() {
        assertEquals(OrbVisualState.LISTENING, state(audio = AudioUiMode.LISTENING, motion = MotionState.EXECUTING))
        assertEquals(OrbVisualState.SPEAKING, state(audio = AudioUiMode.SPEAKING))
    }

    @Test fun approvalAndVerificationAreDistinct() {
        assertEquals(OrbVisualState.WAITING_APPROVAL, state(motion = MotionState.AWAITING_APPROVAL))
        assertEquals(OrbVisualState.VERIFYING, state(motion = MotionState.COMPLETED))
        assertEquals(OrbVisualState.VERIFIED, state(motion = MotionState.VERIFIED))
    }

    @Test fun generationExecutionAndOfflineAreDistinct() {
        assertEquals(OrbVisualState.GENERATING, state(generating = true))
        assertEquals(OrbVisualState.EXECUTING, state(busy = true))
        assertEquals(OrbVisualState.OFFLINE, state(offline = true))
        assertEquals(OrbVisualState.STANDBY, state())
    }

    @Test fun errorsOverrideOfflineAndBusy() {
        assertEquals(OrbVisualState.ERROR, state(motion = MotionState.FAILED, offline = true, busy = true))
    }
}
