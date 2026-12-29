package com.deadshot.ai.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Modifier
import kotlin.math.PI
import kotlin.math.sin

/**
 * App-owned frame clock. It derives motion directly from display frames
 * rather than Compose's animator-duration scale or Android's global animator
 * duration setting. The owner explicitly requires product motion to remain
 * active when that system setting is zero; reduced/low-resource modes lower
 * intensity but do not silently turn the product motion runtime off.
 *
 * A single clock is provided to the UI tree; only composables that read the
 * provided State are invalidated on each display frame.
 */
@Stable
data class MotionFrame(val elapsedMillis: Long = 0L) {
    /** A bounded ease-out entrance derived only from elapsed display-frame time. */
    fun entranceProgress(durationMillis: Long): Float {
        require(durationMillis > 0L) { "Motion duration must be positive." }
        val linear = (elapsedMillis.toDouble() / durationMillis.toDouble()).coerceIn(0.0, 1.0)
        val remaining = 1.0 - linear
        return (1.0 - remaining * remaining * remaining).toFloat()
    }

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
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var originNanos = 0L
            while (true) {
                withFrameNanos { frameNanos ->
                    if (originNanos == 0L) originNanos = frameNanos
                    val elapsed = ((frameNanos - originNanos).coerceAtLeast(0L)) / 1_000_000L
                    state.value = MotionFrame(elapsed)
                }
            }
        }
    }
    return state
}

/**
 * A bounded spring-like entrance for newly appearing UI. Unlike animated
 * visibility APIs, this uses the app frame clock directly and completes after
 * a short fixed duration, so list content does not keep an idle frame loop.
 */
@Composable
fun MotionEntrance(
    key: String,
    durationMillis: Long = 420L,
    content: @Composable () -> Unit
) {
    require(durationMillis in 120L..1_200L) { "Entrance duration is outside the supported range." }
    val progress = remember(key) { mutableStateOf(0f) }
    LaunchedEffect(key, durationMillis) {
        val start = withFrameNanos { it }
        while (progress.value < 1f) {
            withFrameNanos { now ->
                val elapsedMillis = ((now - start).coerceAtLeast(0L)) / 1_000_000L
                progress.value = MotionFrame(elapsedMillis).entranceProgress(durationMillis)
            }
        }
    }
    androidx.compose.foundation.layout.Box(
        modifier = androidx.compose.ui.Modifier.graphicsLayer {
            alpha = progress.value
            val inverse = 1f - progress.value
            translationY = inverse * 16.dp.toPx()
            scaleX = 0.985f + progress.value * 0.015f
            scaleY = 0.985f + progress.value * 0.015f
        },
        content = { content() }
    )
}
