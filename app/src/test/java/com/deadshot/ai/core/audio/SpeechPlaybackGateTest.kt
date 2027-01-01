package com.deadshot.ai.core.audio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechPlaybackGateTest {
    @Test
    fun ownerStopInvalidatesRequestsThatAreWaitingForPlaybackMutex() {
        val gate = SpeechPlaybackGate()
        val pending = gate.capture()

        gate.invalidate()

        assertFalse(gate.isCurrent(pending))
    }

    @Test
    fun aNewRequestCanPlayAfterThePreviousStop() {
        val gate = SpeechPlaybackGate()
        val previous = gate.capture()
        gate.invalidate()
        val next = gate.capture()

        assertFalse(gate.isCurrent(previous))
        assertTrue(gate.isCurrent(next))
    }

    @Test
    fun repeatedStopRequestsContinueInvalidatingEarlierRequests() {
        val gate = SpeechPlaybackGate()
        val first = gate.capture()
        gate.invalidate()
        val second = gate.capture()
        gate.invalidate()

        assertFalse(gate.isCurrent(first))
        assertFalse(gate.isCurrent(second))
        assertTrue(gate.isCurrent(gate.capture()))
    }
}
