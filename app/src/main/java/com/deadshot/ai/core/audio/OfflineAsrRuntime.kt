package com.deadshot.ai.core.audio

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.math.sqrt

data class OfflineTranscription(val text: String, val language: String)

internal data class HttpContentRange(val start: Long, val end: Long, val total: Long)

internal object ContentRangeParser {
    private val pattern = Regex("""^bytes\\s+(\\d+)-(\\d+)/(\\d+)$""", RegexOption.IGNORE_CASE)

    fun parse(value: String): HttpContentRange? {
        val match = pattern.matchEntire(value.trim()) ?: return null
        val start = match.groupValues[1].toLongOrNull() ?: return null
        val end = match.groupValues[2].toLongOrNull() ?: return null
        val total = match.groupValues[3].toLongOrNull() ?: return null
        if (start > end || end >= total || total <= 0L) return null
        return HttpContentRange(start, end, total)
    }
}

/**
 * Offline Speech-to-Text facade backed by Telegram TinyASR.
 *
 * Bengali and English model packs are installed and verified by TinyAsrRuntime.
 * TinyASR includes the command-transcription VAD; a second Silero ASR model is
 * not required. The existing wake-word engine remains an optional, separate feature.
 */
class OfflineAsrRuntime(context: Context) {
    private val appContext = context.applicationContext
    private val tinyAsr = TinyAsrRuntime(appContext)

    val isInstalled: Boolean
        get() = tinyAsr.isInstalled

    val installedSizeBytes: Long
        get() = tinyAsr.installedSizeBytes

    /** Installs verified Bengali + English model packs and their shared helper models. */
    suspend fun downloadModel() {
        tinyAsr.installModels()
    }

    suspend fun verifyInstalled(): Boolean = tinyAsr.verifyInstalled()

    /** Records one utterance, ending after a silence tail or 15 seconds. */
    suspend fun recordAndTranscribe(onStatus: (String) -> Unit = {}): OfflineTranscription =
        withContext(Dispatchers.IO) {
            require(isInstalled) { "Install the offline TinyASR Bengali and English speech models first." }
            requireInferenceHeadroom()
            if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                throw SecurityException("Microphone permission is required for offline speech recognition.")
            }

            val sampleRate = SAMPLE_RATE
            val minBuffer = AudioRecord.getMinBufferSize(
                sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
            )
            require(minBuffer > 0) { "Android could not allocate the microphone input buffer." }

            val buffer = ShortArray(FRAME_SAMPLES)
            val audio = ArrayList<Float>(sampleRate * MAX_RECORD_SECONDS)
            val recorder = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuffer * 2, buffer.size * 2)
            )
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                recorder.release()
                throw IOException("Android microphone could not be initialized.")
            }

            var speechStarted = false
            var trailingSilenceSamples = 0
            try {
                recorder.startRecording()
                onStatus("Listening offline with TinyASR… speak now.")
                while (audio.size < sampleRate * MAX_RECORD_SECONDS) {
                    currentCoroutineContext().ensureActive()
                    val read = recorder.read(buffer, 0, buffer.size, AudioRecord.READ_BLOCKING)
                    if (read < 0) throw IOException("Microphone read failed with code $read.")
                    if (read == 0) continue
                    var energy = 0.0
                    for (index in 0 until read) {
                        val value = buffer[index].toInt()
                        energy += value.toDouble() * value.toDouble()
                        audio.add(value / 32768.0f)
                    }
                    val rms = sqrt(energy / read) / 32768.0
                    if (rms >= SPEECH_RMS_THRESHOLD) {
                        speechStarted = true
                        trailingSilenceSamples = 0
                    } else if (speechStarted) {
                        trailingSilenceSamples += read
                        if (trailingSilenceSamples >= sampleRate * SILENCE_TAIL_SECONDS) break
                    } else if (audio.size >= sampleRate * INITIAL_SPEECH_TIMEOUT_SECONDS) {
                        break
                    }
                }
            } finally {
                runCatching { recorder.stop() }
                recorder.release()
            }

            require(speechStarted) { "No speech was detected. Speak a little louder and try again." }
            require(audio.size >= sampleRate / 2) { "No usable microphone audio was captured." }
            requireInferenceHeadroom()
            onStatus("Transcribing on-device with TinyASR…")
            tinyAsr.transcribe(FloatArray(audio.size) { audio[it] })
        }

    /**
     * Transcribes an utterance already captured by DeadshotAudioCaptureService.
     * This path does not open a second AudioRecord; the shared capture service remains
     * the only microphone owner.
     */
    suspend fun transcribeSamples(samples: FloatArray): OfflineTranscription = withContext(Dispatchers.IO) {
        require(isInstalled) { "Install the offline TinyASR Bengali and English speech models first." }
        require(samples.size in (SAMPLE_RATE / 2)..(SAMPLE_RATE * MAX_RECORD_SECONDS)) {
            "Speech utterance must be between 0.5 and 15 seconds."
        }
        requireInferenceHeadroom()
        tinyAsr.transcribe(samples)
    }

    /**
     * TinyASR's published working set is modest. Do not impose a large fixed RAM
     * threshold; only defer inference when Android itself reports low-memory pressure.
     */
    suspend fun requireInferenceHeadroom() = withContext(Dispatchers.IO) {
        val manager = appContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memory = ActivityManager.MemoryInfo()
        manager.getMemoryInfo(memory)
        require(!memory.lowMemory) {
            "Android is reporting low-memory pressure. Close background apps and retry voice recognition."
        }
    }

    companion object {
        private const val SAMPLE_RATE = 16_000
        private const val FRAME_SAMPLES = 320
        private const val MAX_RECORD_SECONDS = 15
        private const val INITIAL_SPEECH_TIMEOUT_SECONDS = 7
        private const val SILENCE_TAIL_SECONDS = 1.2
        private const val SPEECH_RMS_THRESHOLD = 0.012
    }
}
