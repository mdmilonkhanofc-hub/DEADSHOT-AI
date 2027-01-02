package com.deadshot.ai.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionFrameClockTest {
    @Test
    fun normalMotionRetainsItsFullAmplitude() {
        val peak = MotionFrame(elapsedMillis = 0L, intensity = 1f)
        val quarterCycle = MotionFrame(elapsedMillis = 250L, intensity = 1f)
        assertEquals(1f, peak.oscillation(periodMillis = 1_000L, phaseRadians = Math.PI / 2), 0.0001f)
        assertEquals(90f, quarterCycle.rotation(periodMillis = 1_000L, degrees = 360f), 0.0001f)
    }

    @Test
    fun reducedMotionKeepsAStableBaselineAndSmallNonZeroVariation() {
        val frame = MotionFrame(elapsedMillis = 250L, intensity = 0.12f)
        val value = frame.oscillation(periodMillis = 1_000L, phaseRadians = 0.0)

        assertEquals(0.56f, value, 0.0001f)
        assertTrue(value > 0.5f)
        assertTrue(value < 0.57f)
        assertEquals(10.8f, frame.rotation(periodMillis = 1_000L, degrees = 360f), 0.0001f)
    }

    @Test
    fun reducedMotionNeverExceedsTheRequestedAmplitude() {
        val normal = MotionFrame(elapsedMillis = 250L, intensity = 1f).oscillation(1_000L)
        val reduced = MotionFrame(elapsedMillis = 250L, intensity = 0.2f).oscillation(1_000L)

        assertTrue(kotlin.math.abs(reduced - 0.5f) < kotlin.math.abs(normal - 0.5f))
    }

    @Test(expected = IllegalArgumentException::class)
    fun zeroIntensityIsRejectedBecauseProductIdentityMotionMustRemainNonZero() {
        MotionFrame(elapsedMillis = 0L, intensity = 0f)
    }
}
