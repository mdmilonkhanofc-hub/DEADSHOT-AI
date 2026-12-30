package com.deadshot.ai.ui

import com.deadshot.ai.core.skills.MotionIntensity

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionFrameTest {
    @Test fun productComposeTransitionsKeepNormalDurationWhenSystemScaleIsZero() {
        assertEquals(1f, DeadshotMotionDurationScale.scaleFactor, 0.0001f)
    }

    @Test fun entranceProgressUsesElapsedFrameTimeAndCompletesAtItsOwnDuration() {
        val samples = listOf(0L, 250L, 500L, 750L, 1_000L)
            .map { MotionFrame(it).entranceProgress(1_000L) }

        assertEquals(0f, samples.first(), 0.0001f)
        assertTrue(samples.zipWithNext().all { (left, right) -> right >= left })
        assertTrue(samples[2] > 0.8f)
        assertEquals(1f, samples.last(), 0.0001f)
    }

    @Test fun entranceProgressRejectsInvalidDurations() {
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            MotionFrame(0L).entranceProgress(0L)
        }
    }

    @Test fun oscillationIsBoundedAndRepeats() {
        val start = MotionFrame(0L).oscillation(1_000L)
        val quarter = MotionFrame(250L).oscillation(1_000L)
        val half = MotionFrame(500L).oscillation(1_000L)
        val repeat = MotionFrame(1_000L).oscillation(1_000L)
        assertEquals(0.5f, start, 0.0001f)
        assertEquals(1f, quarter, 0.0001f)
        assertEquals(0.5f, half, 0.0001f)
        assertEquals(start, repeat, 0.0001f)
    }

    @Test fun phaseOffsetChangesTheOscillationWithoutChangingBounds() {
        val values = (0L..1_000L step 25L).map {
            MotionFrame(it).oscillation(1_000L, phaseRadians = Math.PI / 2.0)
        }
        assertTrue(values.all { it in 0f..1f })
        assertTrue(values.distinct().size > 10)
    }

    @Test fun rotationIsMonotonicWithinOneCycleAndWrapsAtTheCycleBoundary() {
        assertEquals(0f, MotionFrame(0L).rotation(2_000L), 0.0001f)
        assertEquals(90f, MotionFrame(500L).rotation(2_000L), 0.0001f)
        assertEquals(180f, MotionFrame(1_000L).rotation(2_000L), 0.0001f)
        assertEquals(0f, MotionFrame(2_000L).rotation(2_000L), 0.0001f)
    }

    @Test fun invalidPeriodsAreRejected() {
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            MotionFrame(0L).oscillation(0L)
        }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            MotionFrame(0L).rotation(-1L)
        }
    }
}
