package com.deadshot.ai.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.lazy.LazyListState
import kotlin.math.abs
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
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

/**
 * Instrumentation-only switch for disabling the continuously publishing app frame
 * clock while Espresso/Compose UI tests inspect semantics and navigation.
 *
 * Production motion remains enabled; the test rule sets this before MainActivity starts.
 */
internal object MotionFrameClockTestControl {
    @Volatile
    var freezeContinuousUpdates: Boolean = false
}

val LocalMotionFrame = staticCompositionLocalOf<State<MotionFrame>> {
    mutableStateOf(MotionFrame())
}

val LocalMotionIntensity = staticCompositionLocalOf { 1f }

internal enum class MotionThermalLevel { NORMAL, LIGHT, MODERATE, SEVERE, CRITICAL }

/** Pure policy so resource-aware intensity can be regression-tested without Android hardware. */
internal object MotionIntensityPolicy {
    const val MIN_IDENTITY_INTENSITY = 0.12f

    fun resolve(
        animatorScale: Float,
        powerSaveMode: Boolean,
        thermalLevel: MotionThermalLevel
    ): Float {
        val safeAnimatorScale = animatorScale.takeIf { it.isFinite() && it >= 0f } ?: 1f
        val animatorIntensity = if (safeAnimatorScale <= 0.01f) {
            MIN_IDENTITY_INTENSITY
        } else {
            safeAnimatorScale.coerceIn(0.2f, 1f)
        }
        val powerSaveScale = if (powerSaveMode) 0.55f else 1f
        val thermalScale = when (thermalLevel) {
            MotionThermalLevel.NORMAL -> 1f
            MotionThermalLevel.LIGHT -> 0.85f
            MotionThermalLevel.MODERATE -> 0.70f
            MotionThermalLevel.SEVERE -> 0.45f
            MotionThermalLevel.CRITICAL -> 0.25f
        }
        return (animatorIntensity * powerSaveScale * thermalScale)
            .coerceIn(MIN_IDENTITY_INTENSITY, 1f)
    }
}

private fun currentMotionIntensity(context: Context): Float {
    val animatorScale = runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
    }.getOrDefault(1f)
    val powerManager = runCatching {
        context.getSystemService(PowerManager::class.java)
    }.getOrNull()
    val thermalLevel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && powerManager != null) {
        @Suppress("NewApi")
        when (powerManager.currentThermalStatus) {
            PowerManager.THERMAL_STATUS_LIGHT -> MotionThermalLevel.LIGHT
            PowerManager.THERMAL_STATUS_MODERATE -> MotionThermalLevel.MODERATE
            PowerManager.THERMAL_STATUS_SEVERE -> MotionThermalLevel.SEVERE
            PowerManager.THERMAL_STATUS_CRITICAL,
            PowerManager.THERMAL_STATUS_EMERGENCY,
            PowerManager.THERMAL_STATUS_SHUTDOWN -> MotionThermalLevel.CRITICAL
            else -> MotionThermalLevel.NORMAL
        }
    } else MotionThermalLevel.NORMAL
    return MotionIntensityPolicy.resolve(
        animatorScale = animatorScale,
        powerSaveMode = powerManager?.isPowerSaveMode == true,
        thermalLevel = thermalLevel
    )
}

@Composable
fun rememberMotionIntensity(): Float {
    val context = LocalContext.current.applicationContext
    val lifecycleOwner = LocalLifecycleOwner.current
    val intensity = remember(context) { mutableStateOf(currentMotionIntensity(context)) }

    DisposableEffect(context, lifecycleOwner) {
        val handler = Handler(Looper.getMainLooper())
        val refresh = { intensity.value = currentMotionIntensity(context) }

        val animatorObserver = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) = refresh()
        }
        val animatorScaleUri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
        context.contentResolver.registerContentObserver(animatorScaleUri, false, animatorObserver)

        val powerSaveReceiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context?, intent: Intent?) = refresh()
        }
        val powerSaveFilter = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        val receiverRegistered = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(powerSaveReceiver, powerSaveFilter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                context.registerReceiver(powerSaveReceiver, powerSaveFilter)
            }
            true
        }.getOrDefault(false)

        val powerManager = runCatching { context.getSystemService(PowerManager::class.java) }.getOrNull()
        val thermalListener = PowerManager.OnThermalStatusChangedListener { refresh() }
        val thermalListenerRegistered = if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && powerManager != null
        ) {
            @Suppress("NewApi")
            runCatching {
                powerManager.addThermalStatusListener(context.mainExecutor, thermalListener)
                true
            }.getOrDefault(false)
        } else false

        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh()
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        refresh()

        onDispose {
            context.contentResolver.unregisterContentObserver(animatorObserver)
            if (receiverRegistered) runCatching { context.unregisterReceiver(powerSaveReceiver) }
            if (thermalListenerRegistered && powerManager != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                @Suppress("NewApi")
                runCatching { powerManager.removeThermalStatusListener(thermalListener) }
            }
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
        }
    }

    return intensity.value
}

@Composable
fun rememberMotionFrameClock(intensity: Float): State<MotionFrame> {
    val state = remember { mutableStateOf(MotionFrame()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, intensity, MotionFrameClockTestControl.freezeContinuousUpdates) {
        if (MotionFrameClockTestControl.freezeContinuousUpdates) {
            // Use a settled frame so entrance effects are complete while oscillating
            // decorative elements remain deterministic and do not keep Espresso busy.
            state.value = MotionFrame(elapsedMillis = 60_000L, intensity = intensity)
            return@LaunchedEffect
        }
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
