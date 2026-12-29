package com.deadshot.ai.core.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveScreenChangeGateTest {
    @Test
    fun firstFrameTriggersAnalysisAndIdenticalFrameSkipsJpegAndOcr() {
        LiveScreenShareSession.markStarted()
        try {
            val first = IntArray(FrameChangeDetector.SAMPLE_COUNT) { 96 }
            assertTrue(LiveScreenShareSession.shouldAnalyzeSignature(first))
            LiveScreenShareSession.publishFrame(byteArrayOf(1, 2, 3), first)

            val nextIdentical = first.copyOf()
            assertFalse(LiveScreenShareSession.shouldAnalyzeSignature(nextIdentical))
            LiveScreenShareSession.publishUnchangedFrame()

            val state = LiveScreenShareSession.state.value
            assertEquals(2L, state.frameCount)
            assertEquals(1L, state.changedFrameCount)
            assertTrue(state.status.contains("JPEG encoding and OCR skipped"))
            assertEquals(1, LiveScreenShareSession.latestFrameCopy()?.size)
        } finally {
            LiveScreenShareSession.markStopped()
        }
    }

    @Test
    fun changedGridTriggersASecondAnalysis() {
        LiveScreenShareSession.markStarted()
        try {
            val first = IntArray(FrameChangeDetector.SAMPLE_COUNT) { 30 }
            LiveScreenShareSession.publishFrame(byteArrayOf(1), first)
            val changed = first.copyOf()
            for (i in 0 until FrameChangeDetector.SAMPLE_COUNT) {
                changed[i] = 220
            }
            assertTrue(LiveScreenShareSession.shouldAnalyzeSignature(changed))
        } finally {
            LiveScreenShareSession.markStopped()
        }
    }

    @Test
    fun stoppedSessionDoesNotScheduleAnalysis() {
        LiveScreenShareSession.markStopped()
        val signature = IntArray(FrameChangeDetector.SAMPLE_COUNT)
        assertFalse(LiveScreenShareSession.shouldAnalyzeSignature(signature))
    }
}
