package com.deadshot.ai.core.audio

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.Closeable
import java.util.concurrent.atomic.AtomicBoolean

fun interface AudioIntelligenceSessionFactory {
    suspend fun create(context: Context, scope: CoroutineScope): Closeable?
}

object AudioIntelligenceServiceBridge {
    @Volatile var factory: AudioIntelligenceSessionFactory? = null
}

/** Explicit Start Listening works without Wake Word; wake-word activation remains optional. */
class DeadshotAudioSessionFactory(
    private val installer: AudioModelPackInstaller,
    private val asr: SpeechRecognitionRuntime,
    private val onTranscript: suspend (OfflineTranscription) -> String,
    private val onEnvironmentEvents: (List<DetectedSoundEvent>) -> Unit = {}
) : AudioIntelligenceSessionFactory {
    override suspend fun create(context: Context, scope: CoroutineScope): Closeable? {
        if (!asr.verifyInstalled()) return null
        val wake = installer.installedWakeWordModelOrNull()
        val environment = if (AudioMonitoringPreferences.isEnvironmentMonitoringEnabled(context)) {
            installer.installedEnvironmentalSoundModelOrNull()?.let { model ->
                SherpaEnvironmentalSoundProcessor(
                    modelPath = model.modelFile.absolutePath,
                    labelsPath = model.labelsFile.absolutePath,
                    onEvents = onEnvironmentEvents
                )
            }
        } else null

        lateinit var coordinator: AudioIntelligenceCoordinator
        val commandProcessor = SharedStreamCommandTranscriber(
            asr = asr,
            scope = scope,
            onTranscript = { transcription ->
                val id = AudioUiStateStore.transcript(transcription.text)
                scope.launch {
                    try {
                        val response = onTranscript(transcription)
                        AudioUiStateStore.response(id, response)
                    } catch (cancelled: CancellationException) {
                        AudioUiStateStore.thinkingFinished("Voice request cancelled.")
                        throw cancelled
                    } catch (failure: Exception) {
                        AudioUiStateStore.error("Voice request failed: ${failure.message ?: failure.javaClass.simpleName}")
                    } catch (failure: LinkageError) {
                        AudioUiStateStore.error("Voice runtime failed: ${failure.message ?: failure.javaClass.simpleName}")
                    }
                }
            },
            onError = { failure ->
                AudioUiStateStore.error("Voice capture or transcription failed: ${failure.message ?: failure.javaClass.simpleName}")
            },
            onCommandComplete = { if (wake != null) coordinator.finishCommand() }
        )

        return if (wake != null) {
            val wakeProcessor = SherpaWakeWordProcessor(
                modelConfig = wake.config,
                keywordsFile = wake.keywordsFile.absolutePath,
                onWakeWord = { coordinator.onWakeWordDetected(it) }
            )
            coordinator = AudioIntelligenceCoordinator(
                wakeWordProcessor = wakeProcessor,
                commandVadProcessor = commandProcessor,
                environmentProcessor = environment,
                onWakeWord = { AudioUiStateStore.listening() }
            )
            coordinator.attach()
            coordinator.setEnvironmentMonitoring(environment != null)
            AudioUiStateStore.armed()
            coordinator
        } else {
            DirectCommandListeningSession(commandProcessor, environment).also {
                it.attach()
                AudioUiStateStore.listening()
            }
        }
    }
}

private class DirectCommandListeningSession(
    private val commandProcessor: AudioFrameProcessor,
    private val environmentProcessor: AudioFrameProcessor?
) : AudioFrameProcessor, Closeable {
    private val closed = AtomicBoolean(false)
    fun attach() {
        check(!closed.get()) { "Direct listening session is closed." }
        AudioFrameBus.register(this)
    }
    override fun onAudioFrame(samples: FloatArray, sampleRate: Int) {
        if (closed.get()) return
        commandProcessor.onAudioFrame(samples, sampleRate)
        environmentProcessor?.onAudioFrame(samples, sampleRate)
    }
    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        AudioFrameBus.unregister(this)
        (commandProcessor as? Closeable)?.close()
        (environmentProcessor as? Closeable)?.close()
    }
}

/** Bounded 16 kHz mono utterance segmentation; TinyASR supplies the integrated neural VAD. */
class SharedStreamCommandTranscriber(
    private val asr: SpeechRecognitionRuntime,
    private val scope: CoroutineScope,
    private val onTranscript: suspend (OfflineTranscription) -> Unit,
    private val onError: (Throwable) -> Unit,
    private val onCommandComplete: () -> Unit
) : AudioFrameProcessor, Closeable {
    private val closed = AtomicBoolean(false)
    private val processing = AtomicBoolean(false)
    private val lock = Any()
    private val preRoll = ArrayDeque<FloatArray>()
    private val utterance = ArrayList<FloatArray>()
    private var speechStarted = false
    private var elapsedSinceStart = 0
    private var trailingSilence = 0
    private var utteranceSamples = 0

    override fun onAudioFrame(samples: FloatArray, sampleRate: Int) {
        if (closed.get() || processing.get() || sampleRate != SAMPLE_RATE || samples.isEmpty()) return
        var completed: FloatArray? = null
        var timedOut = false
        synchronized(lock) {
            if (closed.get() || processing.get()) return
            val frame = samples.copyOf()
            val voice = rms(frame) >= SPEECH_RMS_THRESHOLD
            if (!speechStarted) {
                elapsedSinceStart += frame.size
                preRoll.addLast(frame)
                while (preRoll.size > PRE_ROLL_FRAMES) preRoll.removeFirst()
                if (voice) {
                    speechStarted = true
                    while (preRoll.isNotEmpty()) {
                        val item = preRoll.removeFirst()
                        utterance.add(item)
                        utteranceSamples += item.size
                    }
                } else if (elapsedSinceStart >= SAMPLE_RATE * INITIAL_SPEECH_TIMEOUT_SECONDS) {
                    resetLocked()
                    timedOut = true
                }
            } else {
                utterance.add(frame)
                utteranceSamples += frame.size
                if (voice) trailingSilence = 0 else trailingSilence += frame.size
                if (trailingSilence >= SAMPLE_RATE * SILENCE_TAIL_SECONDS ||
                    utteranceSamples >= SAMPLE_RATE * MAX_COMMAND_SECONDS) {
                    if (utteranceSamples >= SAMPLE_RATE / 2) {
                        completed = flattenLocked()
                        processing.set(true)
                    } else {
                        resetLocked()
                        timedOut = true
                    }
                }
            }
        }
        if (timedOut) onCommandComplete()
        val audio = completed ?: return
        scope.launch {
            try {
                val result = asr.transcribeSamples(audio)
                if (!closed.get() && result.text.isNotBlank()) onTranscript(result)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (!closed.get()) onError(failure)
            } catch (failure: LinkageError) {
                if (!closed.get()) onError(IllegalStateException("Native ASR library could not load.", failure))
            } finally {
                synchronized(lock) { resetLocked() }
                processing.set(false)
                if (!closed.get()) onCommandComplete()
            }
        }
    }
    private fun flattenLocked(): FloatArray {
        val result = FloatArray(utteranceSamples)
        var offset = 0
        utterance.forEach { frame ->
            val count = minOf(frame.size, result.size - offset)
            if (count > 0) {
                frame.copyInto(result, offset, 0, count)
                offset += count
            }
        }
        return if (offset == result.size) result else result.copyOf(offset)
    }
    private fun resetLocked() {
        preRoll.clear()
        utterance.clear()
        speechStarted = false
        elapsedSinceStart = 0
        trailingSilence = 0
        utteranceSamples = 0
    }
    private fun rms(samples: FloatArray): Float {
        var energy = 0.0
        samples.forEach { energy += it.toDouble() * it.toDouble() }
        return kotlin.math.sqrt(energy / samples.size).toFloat()
    }
    override fun close() {
        if (closed.compareAndSet(false, true)) synchronized(lock) { resetLocked() }
    }
    companion object {
        private const val SAMPLE_RATE = 16_000
        private const val PRE_ROLL_FRAMES = 3
        private const val INITIAL_SPEECH_TIMEOUT_SECONDS = 7
        private const val SILENCE_TAIL_SECONDS = 1.2
        private const val MAX_COMMAND_SECONDS = 15
        private const val SPEECH_RMS_THRESHOLD = 0.012f
    }
}
