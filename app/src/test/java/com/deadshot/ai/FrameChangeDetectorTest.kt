package com.deadshot.ai

import com.deadshot.ai.core.device.FrameChangeDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameChangeDetectorTest {
    @Test
    fun firstFrameAlwaysTriggersBaselineAnalysis() {
        val current = IntArray(FrameChangeDetector.SAMPLE_COUNT) { 64 }
        val result = FrameChangeDetector.compare(null, current)
        assertTrue(result.significant)
    }

    @Test
    fun identicalFramesAreIgnored() {
        val previous = IntArray(FrameChangeDetector.SAMPLE_COUNT) { 80 }
        val current = previous.copyOf()
        val result = FrameChangeDetector.compare(previous, current)
        assertFalse(result.significant)
        assertEquals(0, result.changedSamples)
        assertEquals(0, result.meanDelta)
    }

    @Test
    fun meaningfulTextOrLayoutChangesTriggerAnalysis() {
        val previous = IntArray(FrameChangeDetector.SAMPLE_COUNT) { 80 }
        val current = previous.copyOf()
        // Four separated cells represent a small but meaningful changed area.
        listOf(33, 34, 65, 66).forEach { current[it] = 220 }
        assertTrue(FrameChangeDetector.compare(previous, current).significant)
    }

    @Test
    fun smallCursorNoiseDoesNotTriggerAnalysis() {
        val previous = IntArray(FrameChangeDetector.SAMPLE_COUNT) { 80 }
        val current = previous.copyOf().also { it[15] = 220 }
        assertFalse(FrameChangeDetector.compare(previous, current).significant)
    }

    @Test
    fun gradualChangeCanAccumulateAgainstTheLastAnalyzedBaseline() {
        val baseline = IntArray(FrameChangeDetector.SAMPLE_COUNT) { 80 }
        val changedCells = listOf(10, 11, 42, 43)
        val intermediate = baseline.copyOf().also { frame -> changedCells.forEach { frame[it] = 86 } }
        val current = baseline.copyOf().also { frame -> changedCells.forEach { frame[it] = 100 } }
        assertFalse(FrameChangeDetector.compare(baseline, intermediate).significant)
        assertTrue(FrameChangeDetector.compare(baseline, current).significant)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidSignatureSize() {
        FrameChangeDetector.compare(null, intArrayOf(1, 2, 3))
    }
}
