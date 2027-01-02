package com.deadshot.ai.core.audio

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.Closeable

fun interface AudioIntelligenceSessionFactory {
    suspend fun create(context: Context, scope: CoroutineScope): Closeable?
}

object AudioIntelligenceServiceBridge {
    @Volatile var factory: AudioIntelligenceSessionFactory? = null
}

/**
 * Creates an offline voice pipeline only from verified, already-installed model packs.
 * It never downloads weights during microphone start and never uploads microphone audio.
 */
class DeadshotAudioSessionFactory(
    private val installer: AudioModelPackInstaller,
    private val asr: OfflineAsrRuntime,
    private val onTranscript: suspend (OfflineTranscription) -> String,
    private val onEnvironmentEvents: (List<DetectedSoundEvent>) -> Unit = {},
    private val releaseLocalModelForAudio: suspend () -> Unit = {}
) : AudioIntelligenceSessionFactory {
    override suspend fun create(context: Context, scope: CoroutineScope): Closeable? {
        AudioPipelineDiagnostics.report(
            AudioPipelineStage.MODEL_INTEGRITY,
            AudioPipelineStatus.CHECKING,
            "Verifying installed offline Whisper assets."
        )
        val asrReady = try {
            asr.verifyInstalled()
        } catch (failure: Exception) {
            AudioPipelineDiagnostics.report(
                AudioPipelineStage.MODEL_INTEGRITY,
                AudioPipelineStatus.FAILED,
                failure.message ?: failure.javaClass.simpleName
            )
            throw failure
        }
        if (!asrReady) {
            AudioPipelineDiagnostics.report(
                AudioPipelineStage.MODEL_INTEGRITY,
                AudioPipelineStatus.UNAVAILABLE,
                "Verified Whisper model files are not installed."
            )
            return null
        }
        AudioPipelineDiagnostics.report(
            AudioPipelineStage.MODEL_INTEGRITY,
            AudioPipelineStatus.SUCCEEDED,
            "Whisper asset hashes and model manifest verified."
        )
        val wake = installer.installedWakeWordModelOrNull()
        if (wake == null) {
            AudioPipelineDiagnostics.report(
                AudioPipelineStage.WAKE_WORD_ENGINE,
                AudioPipelineStatus.UNAVAILABLE,
                "Verified wake-word model pack is not installed."
            )
            return null
        }
        AudioPipelineDiagnostics.report(
            AudioPipelineStage.WAKE_WORD_ENGINE,
            AudioPipelineStatus.CHECKING,
            "Initializing the offline keyword spotter."
        )
        // Whisper Tiny and a local LLM must not compete for the same limited mobile RAM.
        // Only release the GGUF model after all mandatory voice prerequisites are ready.
        releaseLocalModelForAudio()
        // Check real available RAM after releasing the local LLM, before loading voice processors.
        try {
            asr.requireInferenceHeadroom()
        } catch (failure: Exception) {
            AudioPipelineDiagnostics.report(
                AudioPipelineStage.ASR_TRANSCRIPTION,
                AudioPipelineStatus.UNAVAILABLE,
                "Voice inference memory admission failed: " + (failure.message ?: failure.javaClass.simpleName)
            )
            throw failure
        }
        val silero = installer.installedSileroVadModelOrNull()
        val ownedResources = mutableListOf<Closeable>()
        var coordinator: AudioIntelligenceCoordinator? = null
        try {
            val environment = if (AudioMonitoringPreferences.isEnvironmentMonitoringEnabled(context)) {
                installer.installedEnvironmentalSoundModelOrNull()?.let { model ->
                    SherpaEnvironmentalSoundProcessor(
                        modelPath = model.modelFile.absolutePath,
                        labelsPath = model.labelsFile.absolutePath,
                        onEvents = onEnvironmentEvents
                    ).also(ownedResources::add)
                }
            } else null

            val onCommandComplete: () -> Unit = {
                coordinator?.finishCommand()
                Unit
            }
            val transcriptHandler: suspend (OfflineTranscription) -> Unit = { transcription ->
                val id = AudioUiStateStore.transcript(transcription.text)
                AudioPipelineDiagnostics.report(
                    AudioPipelineStage.ASR_TRANSCRIPTION,
                    AudioPipelineStatus.SUCCEEDED,
                    "Offline ASR returned a non-empty transcript."
                )
                AudioPipelineDiagnostics.report(
                    AudioPipelineStage.TRANSCRIPT_DISPATCH,
                    AudioPipelineStatus.RUNNING,
                    "Transcript handed to the local command/chat dispatcher."
                )
                scope.launch {
                    try {
                        val response = onTranscript(transcription)
                        AudioPipelineDiagnostics.report(
                            AudioPipelineStage.TRANSCRIPT_DISPATCH,
                            AudioPipelineStatus.SUCCEEDED,
                            "Transcript dispatch completed."
                        )
                        AudioPipelineDiagnostics.report(
                            AudioPipelineStage.ASSISTANT_RESPONSE,
                            AudioPipelineStatus.SUCCEEDED,
                            "Voice request produced a response."
                        )
                        AudioUiStateStore.response(id, response)
                    } catch (cancelled: CancellationException) {
                        AudioUiStateStore.thinkingFinished("Voice request cancelled.")
                        throw cancelled
                    } catch (failure: Exception) {
                        AudioPipelineDiagnostics.report(
                            AudioPipelineStage.TRANSCRIPT_DISPATCH,
                            AudioPipelineStatus.FAILED,
                            failure.message ?: failure.javaClass.simpleName
                        )
                        AudioPipelineDiagnostics.report(
                            AudioPipelineStage.ASSISTANT_RESPONSE,
                            AudioPipelineStatus.FAILED,
                            failure.message ?: failure.javaClass.simpleName
                        )
                        AudioUiStateStore.error(
                            "Voice request failed: " + (failure.message ?: failure.javaClass.simpleName)
                        )
                    }
                }
            }
            val onError: (Throwable) -> Unit = { failure ->
                AudioPipelineDiagnostics.report(
                    AudioPipelineStage.ASR_TRANSCRIPTION,
                    AudioPipelineStatus.FAILED,
                    failure.message ?: failure.javaClass.simpleName
                )
                AudioUiStateStore.error(
                    "Voice capture or transcription failed: " + (failure.message ?: failure.javaClass.simpleName)
                )
            }
            val commandProcessor: AudioFrameProcessor = if (silero != null) {
                SileroVadCommandTranscriber(
                    modelPath = silero.modelFile.absolutePath,
                    asr = asr,
                    scope = scope,
                    onTranscript = transcriptHandler,
                    onError = onError,
                    onCommandComplete = onCommandComplete
                )
            } else {
                SharedStreamCommandTranscriber(
                    asr = asr,
                    scope = scope,
                    onTranscript = transcriptHandler,
                    onError = onError,
                    onCommandComplete = onCommandComplete
                )
            }
            (commandProcessor as? Closeable)?.let(ownedResources::add)
            AudioPipelineDiagnostics.report(
                AudioPipelineStage.COMMAND_SEGMENTER,
                AudioPipelineStatus.READY,
                if (silero != null) "Silero VAD command segmentation is ready."
                else "Bounded energy-gate segmentation fallback is ready."
            )

            val wakeProcessor = SherpaWakeWordProcessor(
                modelConfig = wake.config,
                keywordsFile = wake.keywordsFile.absolutePath,
                onWakeWord = { detected ->
                    AudioPipelineDiagnostics.report(
                        AudioPipelineStage.WAKE_WORD_DETECTION,
                        AudioPipelineStatus.SUCCEEDED,
                        "Offline keyword spotter detected the configured wake phrase."
                    )
                    coordinator?.onWakeWordDetected(detected)
                    Unit
                },
                onError = { failure ->
                    AudioPipelineDiagnostics.report(
                        AudioPipelineStage.WAKE_WORD_ENGINE,
                        AudioPipelineStatus.FAILED,
                        failure.message ?: failure.javaClass.simpleName
                    )
                }
            )
            AudioPipelineDiagnostics.report(
                AudioPipelineStage.WAKE_WORD_ENGINE,
                AudioPipelineStatus.READY,
                "Sherpa-ONNX keyword spotter initialized."
            )
            ownedResources += wakeProcessor

            val createdCoordinator = AudioIntelligenceCoordinator(
                wakeWordProcessor = wakeProcessor,
                commandVadProcessor = commandProcessor,
                environmentProcessor = environment,
                onWakeWord = {
                    AudioPipelineDiagnostics.report(
                        AudioPipelineStage.WAKE_WORD_DETECTION,
                        AudioPipelineStatus.RUNNING,
                        "Wake phrase accepted; waiting for the owner command."
                    )
                    AudioUiStateStore.listening()
                }
            )
            coordinator = createdCoordinator
            createdCoordinator.attach()
            createdCoordinator.setEnvironmentMonitoring(environment != null)
            AudioPipelineDiagnostics.report(
                AudioPipelineStage.WAKE_WORD_ENGINE,
                AudioPipelineStatus.READY,
                "Offline wake word, command segmentation and ASR are attached to the shared audio stream."
            )

            // Ownership transfers to the coordinator only after successful attachment.
            ownedResources.clear()
            return createdCoordinator
        } catch (failure: Throwable) {
            AudioPipelineDiagnostics.report(
                AudioPipelineStage.WAKE_WORD_ENGINE,
                AudioPipelineStatus.FAILED,
                failure.message ?: failure.javaClass.simpleName
            )
            val activeCoordinator = coordinator
            if (activeCoordinator != null) {
                runCatching { activeCoordinator.close() }
            } else {
                ownedResources.asReversed().forEach { resource ->
                    runCatching { resource.close() }
                }
            }
            throw failure
        }
    }
}

/** Shared microphone stream segmentation; bounded PCM, 300 ms pre-roll and 15 s maximum. */
class SharedStreamCommandTranscriber(
    private val asr: OfflineAsrRuntime,
    private val scope: CoroutineScope,
    private val onTranscript: suspend (OfflineTranscription) -> Unit,
    private val onError: (Throwable) -> Unit,
    private val onCommandComplete: () -> Unit
) : AudioFrameProcessor, Closeable {
    private val closed = java.util.concurrent.atomic.AtomicBoolean(false)
    private val processing = java.util.concurrent.atomic.AtomicBoolean(false)
    private val lock = Any()
    private val preRoll = ArrayDeque<FloatArray>()
    private val utterance = ArrayList<FloatArray>()
    private var speechStarted = false
    private var elapsedSinceWake = 0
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
                elapsedSinceWake += frame.size
                preRoll.addLast(frame)
                while (preRoll.size > PRE_ROLL_FRAMES) preRoll.removeFirst()
                if (voice) {
                    speechStarted = true
                    while (preRoll.isNotEmpty()) {
                        val item = preRoll.removeFirst()
                        utterance.add(item)
                        utteranceSamples += item.size
                    }
                } else if (elapsedSinceWake >= SAMPLE_RATE * INITIAL_SPEECH_TIMEOUT_SECONDS) {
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
                AudioPipelineDiagnostics.report(
                    AudioPipelineStage.ASR_TRANSCRIPTION,
                    AudioPipelineStatus.RUNNING,
                    "Whisper is decoding the captured command audio."
                )
                val result = asr.transcribeSamples(audio)
                if (!closed.get() && result.text.isNotBlank()) onTranscript(result)
                else if (!closed.get()) AudioPipelineDiagnostics.report(
                    AudioPipelineStage.ASR_TRANSCRIPTION,
                    AudioPipelineStatus.FAILED,
                    "Whisper returned an empty transcript."
                )
            } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                if (!closed.get()) onError(failure)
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
        elapsedSinceWake = 0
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

/** Optional Silero VAD segmenter; it has no microphone ownership and caps command duration at 20 s. */
class SileroVadCommandTranscriber(
    modelPath: String,
    private val asr: OfflineAsrRuntime,
    private val scope: CoroutineScope,
    private val onTranscript: suspend (OfflineTranscription) -> Unit,
    private val onError: (Throwable) -> Unit,
    private val onCommandComplete: () -> Unit
) : AudioFrameProcessor, Closeable {
    private val closed = java.util.concurrent.atomic.AtomicBoolean(false)
    private val processing = java.util.concurrent.atomic.AtomicBoolean(false)
    private val timeoutSignalled = java.util.concurrent.atomic.AtomicBoolean(false)
    private val elapsedSamples = java.util.concurrent.atomic.AtomicLong(0L)
    private val vad: SherpaSileroVadProcessor

    init {
        lateinit var instance: SherpaSileroVadProcessor
        instance = SherpaSileroVadProcessor(modelPath) { segment, sampleRate ->
            if (closed.get() || sampleRate != SAMPLE_RATE) return@SherpaSileroVadProcessor
            if (segment.size < MIN_SEGMENT_SAMPLES) {
                instance.reset()
                completeCommand()
                return@SherpaSileroVadProcessor
            }
            if (!processing.compareAndSet(false, true)) return@SherpaSileroVadProcessor
            elapsedSamples.set(0L)
            timeoutSignalled.set(false)
            val owned = segment.copyOf()
            scope.launch {
                try {
                    AudioPipelineDiagnostics.report(
                        AudioPipelineStage.ASR_TRANSCRIPTION,
                        AudioPipelineStatus.RUNNING,
                        "Whisper is decoding the VAD-delimited command audio."
                    )
                    val result = asr.transcribeSamples(owned)
                    if (!closed.get() && result.text.isNotBlank()) onTranscript(result)
                    else if (!closed.get()) AudioPipelineDiagnostics.report(
                        AudioPipelineStage.ASR_TRANSCRIPTION,
                        AudioPipelineStatus.FAILED,
                        "Whisper returned an empty transcript."
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    if (!closed.get()) onError(failure)
                } finally {
                    processing.set(false)
                    if (!closed.get()) {
                        instance.reset()
                        completeCommand()
                    }
                }
            }
        }
        vad = instance
    }

    override fun onAudioFrame(samples: FloatArray, sampleRate: Int) {
        if (closed.get() || processing.get() || sampleRate != SAMPLE_RATE || samples.isEmpty()) return
        val elapsed = elapsedSamples.addAndGet(samples.size.toLong())
        if (elapsed >= MAX_COMMAND_CAPTURE_SAMPLES && !processing.get() &&
            timeoutSignalled.compareAndSet(false, true)) {
            vad.reset()
            completeCommand()
            return
        }
        runCatching { vad.onAudioFrame(samples, sampleRate) }.onFailure { failure ->
            if (!closed.get()) onError(failure)
            if (!closed.get() && !processing.get()) {
                vad.reset()
                completeCommand()
            }
        }
    }

    private fun completeCommand() {
        elapsedSamples.set(0L)
        timeoutSignalled.set(false)
        onCommandComplete()
    }

    override fun close() {
        if (closed.compareAndSet(false, true)) vad.close()
    }

    companion object {
        private const val SAMPLE_RATE = 16_000
        private const val MIN_SEGMENT_SAMPLES = 8_000
        private const val MAX_COMMAND_CAPTURE_SECONDS = 20L
        private const val MAX_COMMAND_CAPTURE_SAMPLES = SAMPLE_RATE * MAX_COMMAND_CAPTURE_SECONDS
    }
}
