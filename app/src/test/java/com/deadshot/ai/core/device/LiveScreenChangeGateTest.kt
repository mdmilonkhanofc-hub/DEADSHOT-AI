package com.deadshot.ai.core.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveScreenChangeGateTest {
    @Test fun firstFrameTriggersAnalysisAndIdenticalFrameIsSkipped() {
        val first = IntArray(FrameChangeDetector.SAMPLE_COUNT) { 96 }
        assertTrue(FrameChangeDetector.compare(null, first).significant)
        assertFalse(FrameChangeDetector.compare(first, first.copyOf()).significant)
        val changed = first.copyOf()
        for (index in 0 until 4) changed[index] = 220
        val result = FrameChangeDetector.compare(first, changed)
        assertTrue(result.significant)
        assertEquals(4, result.changedSamples)
    }

    @Test fun changedScreenSamplesAndLocalOcrUpdateSessionState() {
        LiveScreenShareSession.markStarted()
        try {
            LiveScreenShareSession.recordSample(true, 1_000L, changedSamples = 8, meanDelta = 12)
            val previousText = LiveScreenShareSession.publishOcr(
                1_200L, LocalScreenOcrResult("বাংলা screen text", 91, "ben+eng")
            )
            assertEquals("", previousText)
            val state = LiveScreenShareSession.state.value
            assertTrue(state.active)
            assertEquals(1L, state.sampledFrameCount)
            assertEquals(1L, state.changedFrameCount)
            assertEquals(1L, state.analyzedFrameCount)
            assertEquals("বাংলা screen text", state.lastOcrText)
            assertEquals(91, state.lastOcrConfidencePercent)
            assertTrue(LiveScreenShareSession.assistantContext().contains("untrusted observation"))
        } finally {
            LiveScreenShareSession.markStopped()
        }
        assertFalse(LiveScreenShareSession.isActive)
        assertEquals("", LiveScreenShareSession.state.value.lastOcrText)
        assertEquals("", LiveScreenShareSession.assistantContext())
    }

    @Test fun dashboardSampleUpdatesAreThrottledWithoutLosingCounts() {
        LiveScreenShareSession.markStarted()
        try {
            LiveScreenShareSession.recordSample(true, 1_000L, changedSamples = 10, meanDelta = 20)
            LiveScreenShareSession.recordSample(false, 1_500L)
            assertEquals(1L, LiveScreenShareSession.state.value.sampledFrameCount)
            LiveScreenShareSession.recordSample(false, 2_100L)
            assertEquals(3L, LiveScreenShareSession.state.value.sampledFrameCount)
            assertEquals(1L, LiveScreenShareSession.state.value.changedFrameCount)
        } finally {
            LiveScreenShareSession.markStopped()
        }
    }
}
