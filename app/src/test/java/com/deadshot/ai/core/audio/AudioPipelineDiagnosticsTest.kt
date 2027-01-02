package com.deadshot.ai.core.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioPipelineDiagnosticsTest {
    @Test
    fun reportUpdatesOneSnapshotPerStageAndPreservesStageOrder() {
        AudioPipelineDiagnostics.clear()

        AudioPipelineDiagnostics.report(
            AudioPipelineStage.MODEL_INTEGRITY,
            AudioPipelineStatus.SUCCEEDED,
            "Whisper assets verified.",
            nowEpochMs = 10L
        )
        AudioPipelineDiagnostics.report(
            AudioPipelineStage.MICROPHONE_CAPTURE,
            AudioPipelineStatus.RUNNING,
            "AudioRecord is capturing.",
            nowEpochMs = 20L
        )
        AudioPipelineDiagnostics.report(
            AudioPipelineStage.MODEL_INTEGRITY,
            AudioPipelineStatus.FAILED,
            "A later verification failed.",
            nowEpochMs = 30L
        )

        val result = AudioPipelineDiagnostics.snapshot()
        assertEquals(2, result.size)
        assertEquals(AudioPipelineStage.MODEL_INTEGRITY, result[0].stage)
        assertEquals(AudioPipelineStatus.FAILED, result[0].status)
        assertEquals(30L, result[0].updatedAtEpochMs)
        assertEquals(AudioPipelineStage.MICROPHONE_CAPTURE, result[1].stage)
        assertEquals(AudioPipelineStatus.RUNNING, result[1].status)
    }

    @Test
    fun diagnosticsBoundDetailAndNeverRequireAudioOrTranscriptPayloads() {
        AudioPipelineDiagnostics.clear()
        val detail = "x".repeat(600)

        AudioPipelineDiagnostics.report(
            AudioPipelineStage.ASR_TRANSCRIPTION,
            AudioPipelineStatus.FAILED,
            detail,
            durationMs = -100L
        )

        val snapshot = AudioPipelineDiagnostics.snapshot().single()
        assertEquals(240, snapshot.detail.length)
        assertEquals(0L, snapshot.durationMs)
        assertTrue(snapshot.detail.all { it == 'x' })
    }

    @Test
    fun clearRemovesPreviousProcessDiagnostics() {
        AudioPipelineDiagnostics.report(
            AudioPipelineStage.OFFLINE_TTS_PLAYBACK,
            AudioPipelineStatus.SUCCEEDED,
            "Completed."
        )
        AudioPipelineDiagnostics.clear()
        assertTrue(AudioPipelineDiagnostics.snapshot().isEmpty())
    }
}
