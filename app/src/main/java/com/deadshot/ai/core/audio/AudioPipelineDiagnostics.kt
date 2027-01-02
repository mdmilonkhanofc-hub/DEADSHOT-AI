package com.deadshot.ai.core.audio

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AudioPipelineStage {
    MODEL_INTEGRITY,
    WAKE_WORD_ENGINE,
    COMMAND_SEGMENTER,
    MICROPHONE_PERMISSION,
    FOREGROUND_SERVICE,
    MICROPHONE_CAPTURE,
    WAKE_WORD_DETECTION,
    ASR_TRANSCRIPTION,
    TRANSCRIPT_DISPATCH,
    ASSISTANT_RESPONSE,
    OFFLINE_TTS_INITIALIZATION,
    OFFLINE_TTS_VOICE,
    OFFLINE_TTS_PLAYBACK
}

enum class AudioPipelineStatus { UNKNOWN, CHECKING, READY, RUNNING, SUCCEEDED, FAILED, UNAVAILABLE }

data class AudioPipelineStageSnapshot(
    val stage: AudioPipelineStage,
    val status: AudioPipelineStatus,
    val detail: String,
    val updatedAtEpochMs: Long,
    val durationMs: Long? = null
)

/**
 * Process-local, privacy-safe stage diagnostics for the provider-independent voice path.
 * Only stage/status/timing and bounded error summaries are retained; audio, transcripts,
 * credentials and model payloads are never recorded here.
 */
object AudioPipelineDiagnostics {
    private const val MAX_STAGES = 13
    private val lock = Any()
    private val snapshots = LinkedHashMap<AudioPipelineStage, AudioPipelineStageSnapshot>()
    private val mutableState = MutableStateFlow<List<AudioPipelineStageSnapshot>>(emptyList())
    val state: StateFlow<List<AudioPipelineStageSnapshot>> = mutableState.asStateFlow()

    fun report(
        stage: AudioPipelineStage,
        status: AudioPipelineStatus,
        detail: String,
        durationMs: Long? = null,
        nowEpochMs: Long = System.currentTimeMillis()
    ) = synchronized(lock) {
        snapshots[stage] = AudioPipelineStageSnapshot(
            stage = stage,
            status = status,
            detail = detail.trim().take(240),
            updatedAtEpochMs = nowEpochMs,
            durationMs = durationMs?.coerceAtLeast(0L)
        )
        while (snapshots.size > MAX_STAGES) {
            val oldest = snapshots.keys.firstOrNull() ?: break
            snapshots.remove(oldest)
        }
        mutableState.value = AudioPipelineStage.entries.mapNotNull(snapshots::get)
    }

    fun snapshot(): List<AudioPipelineStageSnapshot> = synchronized(lock) {
        AudioPipelineStage.entries.mapNotNull(snapshots::get)
    }

    fun clear() = synchronized(lock) {
        snapshots.clear()
        mutableState.value = emptyList()
    }
}
