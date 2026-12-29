package com.deadshot.ai.core.device

import kotlin.math.abs

/**
 * Allocation-bounded 8x8 grayscale signature comparison.
 *
 * Signatures are sampled directly from the Android Image plane. This detector
 * does not decode JPEG, allocate a Bitmap, invoke OCR, or load a neural model.
 */
object FrameChangeDetector {
    const val GRID_SIZE = 8
    const val SAMPLE_COUNT = GRID_SIZE * GRID_SIZE
    private const val PER_SAMPLE_DELTA = 20
    private const val MIN_CHANGED_SAMPLES = 6
    private const val MEAN_DELTA_THRESHOLD = 9

    fun hasSignificantChange(previous: IntArray?, current: IntArray): Boolean {
        require(current.size == SAMPLE_COUNT) {
            "Current frame signature must contain exactly $SAMPLE_COUNT grayscale samples."
        }
        require(current.all { it in 0..255 }) {
            "Current frame signature contains an invalid grayscale value."
        }
        if (previous == null) return true
        require(previous.size == SAMPLE_COUNT) {
            "Previous frame signature must contain exactly $SAMPLE_COUNT grayscale samples."
        }
        require(previous.all { it in 0..255 }) {
            "Previous frame signature contains an invalid grayscale value."
        }

        var changedSamples = 0
        var totalDelta = 0L
        for (index in current.indices) {
            val delta = abs(current[index] - previous[index])
            totalDelta += delta
            if (delta >= PER_SAMPLE_DELTA) changedSamples++
        }
        val meanDelta = totalDelta / SAMPLE_COUNT
        return changedSamples >= MIN_CHANGED_SAMPLES || meanDelta >= MEAN_DELTA_THRESHOLD
    }
}
