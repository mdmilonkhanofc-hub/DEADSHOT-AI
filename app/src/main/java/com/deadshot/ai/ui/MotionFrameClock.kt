package com.deadshot.ai.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalContext
import android.provider.Settings
import android.os.Build
import android.os.PowerManager
import androidx.compose.foundation.lazy.LazyListState
import kotlin.math.abs
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.MotionDurationScale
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
data class MotionFrame(val elapsedMillis: Long = 0L, val intensity: Float = 1f) {
    init { require(intensity in 0.12f..1f) { "Motion intensity must stay bounded and non-zero." } }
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
        val raw = ((sin((phase * 2.0 * PI) + phaseRadians) + 1.0) * 0.5).toFloat()
        return 0.5f + (raw - 0.5f) * intensity
    }

    fun rotation(periodMillis: Long, degrees: Float = 360f): Float {
        require(periodMillis > 0L) { "Motion period must be positive." }
        val phase = (elapsedMillis % periodMillis).toFloat() / periodMillis.toFloat()
        return phase * degrees * intensity
    }
}

/**
 * Fixed app-level motion context for first-party Compose transitions.
 * Use for explicitly owner-required product interactions such as the drawer;
 * custom frame-driven motions continue to use MotionFrameClock directly.
 */
internal object DeadshotMotionDurationScale : MotionDurationScale {
    override val scaleFactor: Float = 1f
}

val LocalMotionFrame = staticCompositionLocalOf<State<MotionFrame>> {
    mutableStateOf(MotionFrame())
}

val LocalMotionIntensity = staticCompositionLocalOf { 1f }

@Composable
fun rememberMotionIntensity(): Float {
    val context = LocalContext.current
    return remember(context) {
        // Respect Android's reduced-animation preference without fully disabling
        // the owner's requested identity motion. A zero system scale becomes a
        // subtle, non-zero 12% identity motion rather than a bright animation.
        val systemScale = runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
        }.getOrDefault(1f)
        val powerManager = runCatching {
            context.getSystemService(PowerManager::class.java)
        }.getOrNull()
        val powerSaveScale = if (powerManager?.isPowerSaveMode == true) 0.55f else 1f
        val thermalScale = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && powerManager != null) {
            @Suppress("NewApi")
            when (powerManager.currentThermalStatus) {
                PowerManager.THERMAL_STATUS_LIGHT -> 0.85f
                PowerManager.THERMAL_STATUS_MODERATE -> 0.70f
                PowerManager.THERMAL_STATUS_SEVERE -> 0.45f
                PowerManager.THERMAL_STATUS_CRITICAL,
                PowerManager.THERMAL_STATUS_EMERGENCY,
                PowerManager.THERMAL_STATUS_SHUTDOWN -> 0.25f
                else -> 1f
            }
        } else 1f
        if (systemScale <= 0.01f) {
            0.12f
        } else {
            (systemScale.coerceIn(0.2f, 1f) * powerSaveScale * thermalScale).coerceIn(0.12f, 1f)
        }
    }
}

@Composable
fun rememberMotionFrameClock(): State<MotionFrame> {
    val state = remember { mutableStateOf(MotionFrame()) }
    val intensity = rememberMotionIntensity()
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, intensity) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var originNanos = 0L
            var lastPublishedNanos = 0L
            val minimumFrameIntervalNanos = when {
                intensity <= 0.12f -> 100_000_000L
                intensity < 0.50f -> 50_000_000L
                intensity < 0.75f -> 33_000_000L
                else -> 0L
            }
            while (true) {
                withFrameNanos { frameNanos ->
                    if (originNanos == 0L) originNanos = frameNanos
                    if (minimumFrameIntervalNanos == 0L ||
                        lastPublishedNanos == 0L ||
                        frameNanos - lastPublishedNanos >= minimumFrameIntervalNanos
                    ) {
                        val elapsed = ((frameNanos - originNanos).coerceAtLeast(0L)) / 1_000_000L
                        state.value = MotionFrame(elapsed, intensity)
                        lastPublishedNanos = frameNanos
                    }
                }
            }
        }
    }
    return state
}


/**
 * Scrolls a lazy list using DEADSHOT's own display-frame timeline. This keeps
 * message-arrival motion independent of Android's global animator scale.
 * An estimated pixel distance is corrected against the measured target item
 * after the first pass, avoiding a final abrupt snap in normal message lists.
 */
suspend fun LazyListState.animateScrollToItemWithAppFrames(
    index: Int,
    durationMillis: Long = 340L
) {
    require(durationMillis in 120L..1_200L) { "Scroll duration is outside the supported range." }
    if (index < 0) return

    // Let the newly composed item enter layout before reading the item count.
    var itemCount = layoutInfo.totalItemsCount
    repeat(2) {
        if (itemCount <= index) {
            withFrameNanos { }
            itemCount = layoutInfo.totalItemsCount
        }
    }
    if (itemCount == 0) return

    val targetIndex = index.coerceAtMost(itemCount - 1)
    val currentIndex = firstVisibleItemIndex
    if (targetIndex < currentIndex) {
        scrollToItem(targetIndex)
        return
    }

    val visibleItems = layoutInfo.visibleItemsInfo
    val averageItemHeight = visibleItems
        .map { it.size.toFloat() }
        .average()
        .toFloat()
        .takeIf { it.isFinite() && it > 0f } ?: 240f
    val estimatedDistance = (
        (targetIndex - currentIndex) * averageItemHeight - firstVisibleItemScrollOffset
    ).coerceAtLeast(0f)

    if (estimatedDistance > 0.5f) {
        animateByAppFrames(estimatedDistance, durationMillis)
    }

    val targetItem = layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetIndex }
    if (targetItem == null) {
        scrollToItem(targetIndex)
    } else {
        val correction = (targetItem.offset - layoutInfo.viewportStartOffset).toFloat()
        if (abs(correction) > 1f) {
            animateByAppFrames(correction, (durationMillis / 3L).coerceIn(120L, 360L))
        }
    }
}

private suspend fun LazyListState.animateByAppFrames(distancePx: Float, durationMillis: Long) {
    if (!distancePx.isFinite() || abs(distancePx) < 0.5f) return
    scroll {
        var consumed = 0f
        var progress = 0f
        val startedAt = withFrameNanos { it }
        while (progress < 1f) {
            val frameTime = withFrameNanos { it }
            val elapsedMillis = ((frameTime - startedAt).coerceAtLeast(0L)) / 1_000_000L
            progress = MotionFrame(elapsedMillis).entranceProgress(durationMillis)
            val requested = distancePx * progress
            val delta = requested - consumed
            if (abs(delta) > 0.05f) consumed += scrollBy(delta)
        }
    }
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
    val motionIntensity = LocalMotionIntensity.current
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
            translationY = inverse * 16.dp.toPx() * motionIntensity
            scaleX = 1f - inverse * 0.015f * motionIntensity
            scaleY = 1f - inverse * 0.015f * motionIntensity
        },
        content = { content() }
    )
}
