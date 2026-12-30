package com.deadshot.ai.core.device

/**
 * Deterministic resource gate for changed-frame OCR. It never disables cheap
 * grayscale signature sampling; it only defers the heavier bitmap/OCR stage.
 */
data class ScreenAnalysisLoadSignal(
    val lowMemory: Boolean,
    val availableRamBytes: Long,
    val thermalStatus: Int,
    val audioCaptureActive: Boolean
)

data class ScreenAnalysisLoadDecision(
    val deferOcr: Boolean,
    val minimumOcrIntervalMillis: Long,
    val reason: String
)

object ScreenAnalysisLoadController {
    private const val MIB = 1024L * 1024L
    const val MINIMUM_OCR_RAM_BYTES = 256L * MIB
    const val NORMAL_OCR_INTERVAL_MS = 750L
    const val BUSY_OCR_INTERVAL_MS = 1_500L

    /** Android PowerManager thermal status: severe (4) and critical (5). */
    const val THERMAL_STATUS_SEVERE = 4

    fun decide(signal: ScreenAnalysisLoadSignal): ScreenAnalysisLoadDecision {
        require(signal.availableRamBytes >= 0L) { "Available RAM cannot be negative." }
        require(signal.thermalStatus >= 0) { "Thermal status cannot be negative." }

        if (signal.lowMemory || signal.availableRamBytes < MINIMUM_OCR_RAM_BYTES) {
            return ScreenAnalysisLoadDecision(
                deferOcr = true,
                minimumOcrIntervalMillis = BUSY_OCR_INTERVAL_MS,
                reason = "OCR deferred because Android reports low available RAM; frame-change detection remains active."
            )
        }
        if (signal.thermalStatus >= THERMAL_STATUS_SEVERE) {
            return ScreenAnalysisLoadDecision(
                deferOcr = true,
                minimumOcrIntervalMillis = BUSY_OCR_INTERVAL_MS,
                reason = "OCR deferred because the device is under severe thermal pressure; frame-change detection remains active."
            )
        }
        if (signal.audioCaptureActive || signal.thermalStatus >= 2) {
            return ScreenAnalysisLoadDecision(
                deferOcr = false,
                minimumOcrIntervalMillis = BUSY_OCR_INTERVAL_MS,
                reason = if (signal.audioCaptureActive) {
                    "OCR throttled while the voice pipeline is active."
                } else {
                    "OCR throttled while the device is warm."
                }
            )
        }
        return ScreenAnalysisLoadDecision(
            deferOcr = false,
            minimumOcrIntervalMillis = NORMAL_OCR_INTERVAL_MS,
            reason = "Normal low-resource screen analysis."
        )
    }
}
