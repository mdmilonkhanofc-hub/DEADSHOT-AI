package com.deadshot.ai.core.audio

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.os.Process
import android.os.SystemClock
import android.os.PowerManager
import java.util.concurrent.atomic.AtomicBoolean
import java.io.Closeable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Owner-started shared microphone capture.
 *
 * This service only captures short PCM frames and fans them out to local processors.
 * It does not upload or persist raw audio. KWS/tagging processors are attached separately.
 */
class DeadshotAudioCaptureService : Service() {
    private val running = AtomicBoolean(false)
    /** True only after AudioRecord.startRecording() is confirmed by the platform. */
    private val captureReady = AtomicBoolean(false)
    private val ownerStopRequested = AtomicBoolean(false)
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var intelligenceSession: Closeable? = null
    @Volatile private var startupJob: Job? = null
    val isActive: Boolean get() = running.get()
    @Volatile private var recorder: AudioRecord? = null
    @Volatile private var captureThread: Thread? = null
    @Volatile private var cpuWakeLock: PowerManager.WakeLock? = null
    @Volatile private var lastWakeLockRenewalElapsedMs: Long = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            ownerStopRequested.set(true)
            startupJob?.cancel(CancellationException("Listening stopped by owner during startup."))
            stopCapture()
            AudioUiStateStore.idle("Microphone listening stopped by owner.")
            stopSelf()
            return START_NOT_STICKY
        }
        if (running.get()) {
            // startCapture reserves the session before the capture thread confirms
            // RECORDSTATE_RECORDING. Duplicate START broadcasts during that window
            // must not advertise a microphone session that is not actually listening.
            if (captureReady.get()) showListeningNotification()
            return START_NOT_STICKY
        }
        if (startupJob?.isActive == true) return START_NOT_STICKY
        ownerStopRequested.set(false)
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            AudioPipelineDiagnostics.report(
                AudioPipelineStage.MICROPHONE_PERMISSION,
                AudioPipelineStatus.FAILED,
                "Android RECORD_AUDIO permission is not granted."
            )
            failService("Microphone permission is not granted. Enable RECORD_AUDIO in Android Settings before starting DEADSHOT listening.")
            return START_NOT_STICKY
        }
        AudioPipelineDiagnostics.report(
            AudioPipelineStage.MICROPHONE_PERMISSION,
            AudioPipelineStatus.READY,
            "Android RECORD_AUDIO permission is granted."
        )
        try {
            startMicrophoneForeground()
            acquireCpuWakeLock()
            prepareAudioSessionAndStartCapture()
        } catch (error: Exception) {
            failService("Android could not start the microphone foreground service: ${error.message ?: error.javaClass.simpleName}")
        }
        return START_NOT_STICKY
    }

    /**
     * Verify the offline speech pipeline before opening AudioRecord. Wake-word activation is
     * optional; an explicit Start Listening request must not depend on a separate KWS download.
     */
    private fun prepareAudioSessionAndStartCapture() {
        synchronized(this) {
            if (running.get() || startupJob?.isActive == true) return
            startupJob = serviceScope.launch {
                val startupContext = currentCoroutineContext()
                var preparedSession: Closeable? = null
                try {
                    val factory = AudioIntelligenceServiceBridge.factory
                        ?: throw IllegalStateException("Offline voice intelligence is not configured.")
                    AudioPipelineDiagnostics.report(
                        AudioPipelineStage.MODEL_INTEGRITY,
                        AudioPipelineStatus.CHECKING,
                        "Preparing the verified offline speech-recognition pipeline."
                    )
                    preparedSession = factory.create(applicationContext, serviceScope)
                        ?: throw IllegalStateException(
                            "A verified offline speech-recognition model is required. Wake-word installation is optional."
                        )
                    AudioPipelineDiagnostics.report(
                        AudioPipelineStage.FOREGROUND_SERVICE,
                        AudioPipelineStatus.READY,
                        "Microphone foreground service is active; voice models passed preflight."
                    )
                    startupContext.ensureActive()
                    synchronized(this@DeadshotAudioCaptureService) {
                        startupContext.ensureActive()
                        if (ownerStopRequested.get()) {
                            throw CancellationException("Listening stopped before the microphone session was committed.")
                        }
                        intelligenceSession = preparedSession
                        preparedSession = null
                        if (!startCapture()) {
                            // startCapture reports the concrete Android AudioRecord startup failure.
                            return@launch
                        }
                    }
                } catch (cancelled: CancellationException) {
                    runCatching { preparedSession?.close() }
                    if (!running.get()) {
                        releaseCpuWakeLock()
                        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                    }
                    throw cancelled
                } catch (error: Throwable) {
                    // Native/JNI linkage failures become a visible voice error instead of
                    // closing the Activity. VM-fatal failures are deliberately not swallowed.
                    if (error is VirtualMachineError || error is ThreadDeath) throw error
                    AudioPipelineDiagnostics.report(
                        AudioPipelineStage.FOREGROUND_SERVICE,
                        AudioPipelineStatus.FAILED,
                        error.message ?: error.javaClass.simpleName
                    )
                    runCatching { preparedSession?.close() }
                    failService(
                        "Voice readiness/startup failed: ${error.message ?: error.javaClass.simpleName}"
                    )
                } finally {
                    synchronized(this@DeadshotAudioCaptureService) {
                        startupJob = null
                    }
                }
            }
        }
    }

    private fun failService(message: String) {
        captureReady.set(false)
        running.set(false)
        AudioCaptureController.markActive(false)
        captureThread?.interrupt()
        captureThread = null
        val activeRecorder = recorder
        recorder = null
        if (activeRecorder != null) {
            runCatching { activeRecorder.stop() }
            runCatching { activeRecorder.release() }
        }
        val session = intelligenceSession
        intelligenceSession = null
        runCatching { session?.close() }
        releaseCpuWakeLock()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        AudioUiStateStore.error(message)
        stopSelf()
    }

    private fun startMicrophoneForeground() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "DEADSHOT listening", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Preparing DEADSHOT voice")
            .setContentText("Verifying offline speech recognition. Wake-word activation is optional.")
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        AudioPipelineDiagnostics.report(
            AudioPipelineStage.FOREGROUND_SERVICE,
            AudioPipelineStatus.RUNNING,
            "Android microphone foreground service started."
        )
    }

    private fun showListeningNotification() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("DEADSHOT Audio is listening")
            .setContentText("Offline speech recognition is active. Tap Stop in DEADSHOT to disable listening.")
            .setOngoing(true)
            .build()
        manager.notify(NOTIFICATION_ID, notification)
    }

    /**
     * Keep the CPU awake only while the owner-enabled foreground microphone service
     * is active. This is required for local wake-word detection with the screen off.
     */
    @Synchronized private fun acquireCpuWakeLock() {
        if (cpuWakeLock?.isHeld == true) return
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        cpuWakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "$packageName:DeadshotWakeWord"
        ).apply {
            setReferenceCounted(false)
            acquire(WAKE_LOCK_TIMEOUT_MS)
        }
        lastWakeLockRenewalElapsedMs = SystemClock.elapsedRealtime()
    }

    @Synchronized private fun renewCpuWakeLockIfNeeded() {
        if (!running.get()) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastWakeLockRenewalElapsedMs < WAKE_LOCK_RENEW_INTERVAL_MS) return
        val active = cpuWakeLock ?: return
        active.acquire(WAKE_LOCK_TIMEOUT_MS)
        lastWakeLockRenewalElapsedMs = now
    }

    @Synchronized private fun releaseCpuWakeLock() {
        val active = cpuWakeLock
        cpuWakeLock = null
        lastWakeLockRenewalElapsedMs = 0L
        if (active?.isHeld == true) {
            runCatching { active.release() }
        }
    }

    @Synchronized private fun startCapture(): Boolean {
        // ACTION_STOP cancels startup before taking this same service monitor. Do not
        // let a just-finished model preflight reopen the microphone after owner stop.
        if (ownerStopRequested.get() || startupJob?.isCancelled == true) return false
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            failService("Microphone permission is not granted. Enable RECORD_AUDIO before starting capture.")
            return false
        }
        if (!running.compareAndSet(false, true)) return running.get()
        val minBytes = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBytes <= 0) {
            AudioPipelineDiagnostics.report(
                AudioPipelineStage.MICROPHONE_CAPTURE,
                AudioPipelineStatus.FAILED,
                "Android AudioRecord does not support 16 kHz mono PCM."
            )
            failService("Android AudioRecord does not support the required 16 kHz mono microphone format.")
            return false
        }
        AudioPipelineDiagnostics.report(
            AudioPipelineStage.MICROPHONE_CAPTURE,
            AudioPipelineStatus.RUNNING,
            "Initializing Android AudioRecord (16 kHz, mono, PCM16)."
        )
        val audioRecord = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBytes * 2, FRAME_SAMPLES * 4)
            )
        } catch (error: Exception) {
            AudioPipelineDiagnostics.report(
                AudioPipelineStage.MICROPHONE_CAPTURE,
                AudioPipelineStatus.FAILED,
                error.message ?: error.javaClass.simpleName
            )
            failService("Could not initialize Android AudioRecord: ${error.message ?: error.javaClass.simpleName}")
            return false
        }
        if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
            audioRecord.release()
            AudioPipelineDiagnostics.report(
                AudioPipelineStage.MICROPHONE_CAPTURE,
                AudioPipelineStatus.FAILED,
                "Android AudioRecord returned STATE_UNINITIALIZED."
            )
            failService("Android AudioRecord initialization failed. Check microphone permission and audio focus.")
            return false
        }
        recorder = audioRecord
        val captureWorker = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            val pcm = ShortArray(FRAME_SAMPLES)
            var captureErrorReported = false
            try {
                audioRecord.startRecording()
                check(audioRecord.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    "Android did not enter the recording state."
                }
                check(running.get() && !ownerStopRequested.get()) {
                    "Microphone startup was cancelled by the owner."
                }
                AudioPipelineDiagnostics.report(
                    AudioPipelineStage.MICROPHONE_CAPTURE,
                    AudioPipelineStatus.RUNNING,
                    "AudioRecord is recording and PCM frames are being routed to offline processors."
                )
                captureReady.set(true)
                AudioCaptureController.markActive(true)
                showListeningNotification()
                AudioUiStateStore.armed()
                while (running.get() && !Thread.currentThread().isInterrupted) {
                    renewCpuWakeLockIfNeeded()
                    val count = audioRecord.read(pcm, 0, pcm.size, AudioRecord.READ_BLOCKING)
                    if (count > 0) {
                        val frame = FloatArray(count) { pcm[it] / 32768.0f }
                        AudioFrameBus.publish(frame, SAMPLE_RATE)
                    } else if (count < 0) {
                        break
                    }
                }
            } catch (error: Exception) {
                // Permission can be revoked or Android can invalidate the recorder mid-session.
                if (running.get()) {
                    captureErrorReported = true
                    AudioPipelineDiagnostics.report(
                        AudioPipelineStage.MICROPHONE_CAPTURE,
                        AudioPipelineStatus.FAILED,
                        error.message ?: error.javaClass.simpleName
                    )
                    AudioUiStateStore.error(
                        "Microphone capture stopped: ${error.message ?: error.javaClass.simpleName}"
                    )
                }
            } finally {
                captureReady.set(false)
                AudioCaptureController.markActive(false)
                val endedUnexpectedly = running.getAndSet(false)
                runCatching { audioRecord.stop() }
                audioRecord.release()
                if (recorder === audioRecord) recorder = null
                if (captureThread === Thread.currentThread()) captureThread = null
                releaseCpuWakeLock()
                stopForeground(STOP_FOREGROUND_REMOVE)
                if (endedUnexpectedly && !captureErrorReported) {
                    AudioPipelineDiagnostics.report(
                        AudioPipelineStage.MICROPHONE_CAPTURE,
                        AudioPipelineStatus.FAILED,
                        "AudioRecord ended without an owner stop request."
                    )
                    AudioUiStateStore.error("Microphone capture ended unexpectedly. Start listening again when ready.")
                } else if (!endedUnexpectedly) {
                    AudioPipelineDiagnostics.report(
                        AudioPipelineStage.MICROPHONE_CAPTURE,
                        AudioPipelineStatus.READY,
                        "Microphone capture stopped; raw audio buffers were released."
                    )
                }
                stopSelf()
            }
        }, "Deadshot-AudioCapture")
        captureThread = captureWorker
        try {
            captureWorker.start()
        } catch (failure: Exception) {
            failService("Android could not start the audio capture thread: ${failure.message ?: failure.javaClass.simpleName}")
            return false
        }
        return true
    }

    @Synchronized private fun stopCapture() {
        captureReady.set(false)
        AudioCaptureController.markActive(false)
        running.set(false)
        captureThread?.interrupt()
        captureThread = null
        recorder?.let { runCatching { it.stop() } }
        recorder = null
        val session = intelligenceSession
        intelligenceSession = null
        runCatching { session?.close() }
        releaseCpuWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    override fun onDestroy() {
        ownerStopRequested.set(true)
        startupJob?.cancel(CancellationException("Audio service destroyed."))
        stopCapture()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.deadshot.ai.audio.START"
        const val ACTION_STOP = "com.deadshot.ai.audio.STOP"
        private const val CHANNEL_ID = "deadshot_audio_capture"
        private const val NOTIFICATION_ID = 4107
        private const val SAMPLE_RATE = 16_000
        private const val FRAME_SAMPLES = 1_600 // 100 ms
        private const val WAKE_LOCK_TIMEOUT_MS = 10L * 60L * 1000L
        private const val WAKE_LOCK_RENEW_INTERVAL_MS = 5L * 60L * 1000L
    }
}
