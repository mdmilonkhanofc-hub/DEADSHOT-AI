package com.deadshot.ai.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionIntensityPolicyTest {
    @Test
    fun normalDeviceStateUsesFullMotionIntensity() {
        assertEquals(
            1f,
            MotionIntensityPolicy.resolve(1f, false, MotionThermalLevel.NORMAL),
            0.0001f
        )
    }

    @Test
    fun powerSaverReducesMotionIntensity() {
        val normal = MotionIntensityPolicy.resolve(1f, false, MotionThermalLevel.NORMAL)
        val powerSave = MotionIntensityPolicy.resolve(1f, true, MotionThermalLevel.NORMAL)

        assertEquals(0.55f, powerSave, 0.0001f)
        assertTrue(powerSave < normal)
    }

    @Test
    fun thermalPressureReducesMotionIntensity() {
        val light = MotionIntensityPolicy.resolve(1f, false, MotionThermalLevel.LIGHT)
        val severe = MotionIntensityPolicy.resolve(1f, false, MotionThermalLevel.SEVERE)
        val critical = MotionIntensityPolicy.resolve(1f, false, MotionThermalLevel.CRITICAL)

        assertEquals(0.85f, light, 0.0001f)
        assertEquals(0.45f, severe, 0.0001f)
        assertEquals(0.25f, critical, 0.0001f)
        assertTrue(critical < severe && severe < light)
    }

    @Test
    fun animatorZeroRetainsTheRequiredIdentityMotionFloor() {
        assertEquals(
            MotionIntensityPolicy.MIN_IDENTITY_INTENSITY,
            MotionIntensityPolicy.resolve(0f, false, MotionThermalLevel.NORMAL),
            0.0001f
        )
    }

    @Test
    fun combinedResourcePressureNeverDisablesIdentityMotion() {
        val intensity = MotionIntensityPolicy.resolve(0.3f, true, MotionThermalLevel.CRITICAL)

        assertEquals(
            MotionIntensityPolicy.MIN_IDENTITY_INTENSITY,
            intensity,
            0.0001f
        )
        assertTrue(intensity in 0.12f..1f)
    }

    @Test
    fun nonFiniteAnimatorScaleFallsBackToNormalSystemScale() {
        assertEquals(
            1f,
            MotionIntensityPolicy.resolve(Float.NaN, false, MotionThermalLevel.NORMAL),
            0.0001f
        )
    }
}
