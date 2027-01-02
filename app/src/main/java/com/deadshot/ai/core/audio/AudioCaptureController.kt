package com.deadshot.ai.core.audio

import android.content.Context
import android.content.Intent
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Explicit owner-action entry points for the visible microphone foreground service. */
object AudioCaptureController {
    @Volatile
    var isActive: Boolean = false
        private set

    private val mutableActiveState = MutableStateFlow(false)
    val activeState: StateFlow<Boolean> = mutableActiveState.asStateFlow()

    internal fun markActive(active: Boolean) {
        isActive = active
        mutableActiveState.value = active
    }

    /** Never allow Android foreground-service start exceptions to crash the screen. */
    fun start(context: Context): Boolean {
        if (isActive) return true
        val app = context.applicationContext
        val intent = Intent(app, DeadshotAudioCaptureService::class.java)
            .setAction(DeadshotAudioCaptureService.ACTION_START)
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                app.startForegroundService(intent)
            } else {
                app.startService(intent)
            }
            true
        } catch (failure: SecurityException) {
            AudioUiStateStore.error(
                "Microphone permission or service access was rejected: " +
                    (failure.message ?: failure.javaClass.simpleName)
            )
            false
        } catch (failure: IllegalStateException) {
            AudioUiStateStore.error(
                "Android did not allow the microphone foreground service to start: " +
                    (failure.message ?: failure.javaClass.simpleName)
            )
            false
        } catch (failure: RuntimeException) {
            AudioUiStateStore.error(
                "Microphone service start failed: " +
                    (failure.message ?: failure.javaClass.simpleName)
            )
            false
        }
    }

    fun stop(context: Context): Boolean {
        markActive(false)
        AudioUiStateStore.idle("Microphone listening stopped by owner.")
        return try {
            val app = context.applicationContext
            app.stopService(Intent(app, DeadshotAudioCaptureService::class.java))
        } catch (failure: RuntimeException) {
            AudioUiStateStore.error(
                "Microphone service stop failed: " +
                    (failure.message ?: failure.javaClass.simpleName)
            )
            false
        }
    }
}
