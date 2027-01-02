package com.deadshot.ai.core.audio

import android.content.Context
import android.content.Intent
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

/** Explicit owner-action entry points for the visible microphone foreground service. */
object AudioCaptureController {
    @Volatile
    var isActive: Boolean = false
        private set

    private val startRequested = AtomicBoolean(false)
    private val mutableActiveState = MutableStateFlow(false)
    /** Observable source of truth shared by Chat and Security screens. */
    val activeState: StateFlow<Boolean> = mutableActiveState.asStateFlow()

    internal fun markActive(active: Boolean) {
        isActive = active
        startRequested.set(active)
        mutableActiveState.value = active
    }

    /** Repeated taps while Android is starting the foreground service are coalesced. */
    fun start(context: Context) {
        if (isActive || !startRequested.compareAndSet(false, true)) return
        val intent = Intent(context, DeadshotAudioCaptureService::class.java)
            .setAction(DeadshotAudioCaptureService.ACTION_START)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent)
            else context.startService(intent)
        } catch (error: SecurityException) {
            markActive(false)
            AudioUiStateStore.error("Android denied microphone service startup: ${error.message ?: "permission or foreground-service policy"}")
        } catch (error: IllegalStateException) {
            markActive(false)
            AudioUiStateStore.error("Android could not start microphone listening from the current app state: ${error.message ?: "service start rejected"}")
        }
    }

    fun stop(context: Context) {
        markActive(false)
        AudioUiStateStore.idle("Microphone listening stopped by owner.")
        runCatching { context.stopService(Intent(context, DeadshotAudioCaptureService::class.java)) }
    }
}
