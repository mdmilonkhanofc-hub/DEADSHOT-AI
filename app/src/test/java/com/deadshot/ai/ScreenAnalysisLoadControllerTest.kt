package com.deadshot.ai

import com.deadshot.ai.core.device.ScreenAnalysisLoadController
import com.deadshot.ai.core.device.ScreenAnalysisLoadSignal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenAnalysisLoadControllerTest {
    @Test
    fun normalDeviceUsesTheFastOcrInterval() {
        val decision = ScreenAnalysisLoadController.decide(
            ScreenAnalysisLoadSignal(
                lowMemory = false,
                availableRamBytes = 1_000L * 1024L * 1024L,
                thermalStatus = 0,
                audioCaptureActive = false
            )
        )
        assertFalse(decision.deferOcr)
        assertEquals(ScreenAnalysisLoadController.NORMAL_OCR_INTERVAL_MS, decision.minimumOcrIntervalMillis)
    }

    @Test
    fun voiceCaptureThrottlesOcrWithoutStoppingFrameDetection() {
        val decision = ScreenAnalysisLoadController.decide(
            ScreenAnalysisLoadSignal(
                lowMemory = false,
                availableRamBytes = 1_000L * 1024L * 1024L,
                thermalStatus = 0,
                audioCaptureActive = true
            )
        )
        assertFalse(decision.deferOcr)
        assertEquals(ScreenAnalysisLoadController.BUSY_OCR_INTERVAL_MS, decision.minimumOcrIntervalMillis)
        assertTrue(decision.reason.contains("voice"))
    }

    @Test
    fun lowMemoryDefersHeavyOcr() {
        val decision = ScreenAnalysisLoadController.decide(
            ScreenAnalysisLoadSignal(
                lowMemory = true,
                availableRamBytes = 900L * 1024L * 1024L,
                thermalStatus = 0,
                audioCaptureActive = false
            )
        )
        assertTrue(decision.deferOcr)
        assertTrue(decision.reason.contains("RAM"))
    }

    @Test
    fun severeThermalPressureDefersHeavyOcr() {
        val decision = ScreenAnalysisLoadController.decide(
            ScreenAnalysisLoadSignal(
                lowMemory = false,
                availableRamBytes = 900L * 1024L * 1024L,
                thermalStatus = ScreenAnalysisLoadController.THERMAL_STATUS_SEVERE,
                audioCaptureActive = false
            )
        )
        assertTrue(decision.deferOcr)
        assertTrue(decision.reason.contains("thermal"))
    }

    @Test
    fun warmDeviceThrottlesInsteadOfDeferringOcr() {
        val decision = ScreenAnalysisLoadController.decide(
            ScreenAnalysisLoadSignal(
                lowMemory = false,
                availableRamBytes = 900L * 1024L * 1024L,
                thermalStatus = 2,
                audioCaptureActive = false
            )
        )
        assertFalse(decision.deferOcr)
        assertEquals(ScreenAnalysisLoadController.BUSY_OCR_INTERVAL_MS, decision.minimumOcrIntervalMillis)
    }
}
