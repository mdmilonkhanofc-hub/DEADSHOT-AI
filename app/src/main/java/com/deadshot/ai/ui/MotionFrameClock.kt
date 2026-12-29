package com.deadshot.ai.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import kotlin.math.PI
import kotlin.math.sin

/**
 * App-owned frame clock. It derives motion directly from display frames rather
 * than Compose's animator-duration scale, so the product's visual language
 * remains active when Android's system animation scale is set to zero.
 *
 * A single clock is provided to the UI tree; only composables that read the
 * provided State are invalidated on each display frame.
 */
@Stable
data class MotionFrame(val elapsedMillis: Long = 0L) {
    fun oscillation(periodMillis: Long, phaseRadians: Double = 0.0): Float {
        require(periodMillis > 0L) { "Motion period must be positive." }
        val phase = (elapsedMillis % periodMillis).toDouble() / periodMillis.toDouble()
        return ((sin((phase * 2.0 * PI) + phaseRadians) + 1.0) * 0.5).toFloat()
    }

    fun rotation(periodMillis: Long, degrees: Float = 360f): Float {
        require(periodMillis > 0L) { "Motion period must be positive." }
        val phase = (elapsedMillis % periodMillis).toFloat() / periodMillis.toFloat()
        return phase * degrees
    }
}

val LocalMotionFrame = staticCompositionLocalOf<State<MotionFrame>> {
    mutableStateOf(MotionFrame())
}

@Composable
fun rememberMotionFrameClock(): State<MotionFrame> {
    val state = remember { mutableStateOf(MotionFrame()) }
    LaunchedEffect(Unit) {
        var originNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (originNanos == 0L) originNanos = frameNanos
                val elapsed = ((frameNanos - originNanos).coerceAtLeast(0L)) / 1_000_000L
                state.value = MotionFrame(elapsed)
            }
        }
    }
    return state
}
