package com.deadshot.ai.core.device

import kotlin.math.abs

/**
 * Allocation-bounded perceptual gate for live Android screen frames.
 * The capture service samples a 32x18 luma grid directly from ImageReader's
 * pixel buffer. This detector allocates no Bitmap and invokes no model/OCR.
 */
object FrameChangeDetector {
    const val GRID_COLUMNS = 64
    const val GRID_ROWS = 36
    const val SAMPLE_COUNT = GRID_COLUMNS * GRID_ROWS
    private const val PER_SAMPLE_DELTA = 18
    private const val MIN_CHANGED_SAMPLES = 4
    private const val MEAN_DELTA_THRESHOLD = 5

    data class Change(
        val significant: Boolean,
        val changedSamples: Int,
        val meanDelta: Int
    )

    fun compare(previous: IntArray?, current: IntArray): Change {
        require(current.size == SAMPLE_COUNT) {
            "Current screen signature must contain exactly $SAMPLE_COUNT samples."
        }
        require(current.all { it in 0..255 }) {
            "Screen signature samples must be grayscale values."
        }
        if (previous == null) return Change(true, SAMPLE_COUNT, 255)
        require(previous.size == SAMPLE_COUNT) {
            "Previous screen signature must contain exactly $SAMPLE_COUNT samples."
        }

        var changedSamples = 0
        var totalDelta = 0L
        var maximumDelta = 0
        for (index in current.indices) {
            val delta = abs(current[index] - previous[index])
            totalDelta += delta
            maximumDelta = maxOf(maximumDelta, delta)
            if (delta >= PER_SAMPLE_DELTA) changedSamples++
        }
        val meanDelta = (totalDelta / SAMPLE_COUNT).toInt()
        return Change(
            // A small, persistent local change should accumulate against the last
            // analyzed baseline, while a one-cell high-contrast cursor remains noise.
            significant = changedSamples >= MIN_CHANGED_SAMPLES ||
                meanDelta >= MEAN_DELTA_THRESHOLD ||
                (changedSamples == 1 && maximumDelta in PER_SAMPLE_DELTA..64),
            changedSamples = changedSamples,
            meanDelta = meanDelta
        )
    }

    fun hasSignificantChange(previous: IntArray?, current: IntArray): Boolean =
        compare(previous, current).significant
}
