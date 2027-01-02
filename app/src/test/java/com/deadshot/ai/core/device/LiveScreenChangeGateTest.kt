package com.deadshot.ai.core.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveScreenChangeGateTest {
    @Test
    fun firstFrameAndMeaningfulPixelChangesTriggerAnalysis() {
        val first = IntArray(FrameChangeDetector.SAMPLE_COUNT) { 96 }

        val initial = FrameChangeDetector.compare(null, first)
        assertTrue(initial.significant)

        val identical = FrameChangeDetector.compare(first, first.copyOf())
        assertFalse(identical.significant)
        assertEquals(0, identical.changedSamples)

        val changed = first.copyOf()
        for (index in 0 until 8) changed[index] = 220
        val change = FrameChangeDetector.compare(first, changed)
        assertTrue(change.significant)
        assertTrue(change.changedSamples >= 4)
    }

    @Test
    fun liveSessionTracksSamplesAndClearsCaptureStateWhenStopped() {
        LiveScreenShareSession.markStarted()
        try {
            assertTrue(LiveScreenShareSession.isActive)
            LiveScreenShareSession.recordSample(
                changed = true,
                capturedAtEpochMillis = 1_000L,
                changedSamples = 8,
                meanDelta = 20
            )
            LiveScreenShareSession.recordSample(
                changed = false,
                capturedAtEpochMillis = 2_000L
            )

            val active = LiveScreenShareSession.state.value
            assertEquals(2L, active.sampledFrameCount)
            assertEquals(1L, active.changedFrameCount)
            assertEquals(1_000L, active.lastChangedAtEpochMillis)
            assertEquals(0L, active.analyzedFrameCount)
            assertTrue(active.status.contains("Screen change detected"))
        } finally {
            LiveScreenShareSession.markStopped()
        }

        assertFalse(LiveScreenShareSession.isActive)
        assertEquals(0L, LiveScreenShareSession.state.value.sampledFrameCount)
        assertEquals("", LiveScreenShareSession.state.value.lastOcrText)
    }
}
