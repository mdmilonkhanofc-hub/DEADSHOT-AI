package com.deadshot.ai.core.media

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.RandomAccessFile

class CreatorSoundDesignReceiptTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun receiptOnlyVerifiesExactMasterAndInputTracks() {
        val root = temporary.newFolder("projects")
        val audio = File(root, "audio-project-01/generated/audio").also { assertTrue(it.mkdirs()) }
        val input = File(audio, "narration.wav").also(::writeStereoWave)
        val master = File(audio, "narration-master.wav").also(::writeStereoWave)
        val track = CreatorAudioMixTrack(input, CreatorAudioRole.NARRATION)

        CreatorSoundDesignReceipt.issue(root, "audio-project-01", listOf(track), master)
        assertTrue(CreatorSoundDesignReceipt.verify(root, "audio-project-01", listOf(track), master))

        input.appendBytes(byteArrayOf(1))
        assertFalse(CreatorSoundDesignReceipt.verify(root, "audio-project-01", listOf(track), master))
    }

    @Test
    fun receiptRejectsChangedMasterAndChangedSoundtrackManifest() {
        val root = temporary.newFolder("projects")
        val audio = File(root, "audio-project-02/generated/audio").also { assertTrue(it.mkdirs()) }
        val input = File(audio, "narration.wav").also(::writeStereoWave)
        val master = File(audio, "narration-master.wav").also(::writeStereoWave)
        val track = CreatorAudioMixTrack(input, CreatorAudioRole.NARRATION)
        CreatorSoundDesignReceipt.issue(root, "audio-project-02", listOf(track), master)
        File(audio, "soundtrack-manifest.json").writeText(
            """{"schema_version":1,"project_id":"audio-project-02","stems":[]}""",
            Charsets.UTF_8
        )
        assertFalse(CreatorSoundDesignReceipt.verify(root, "audio-project-02", listOf(track), master))
    }

    private fun writeStereoWave(file: File) {
        val frames = 8_000
        RandomAccessFile(file, "rw").use { out ->
            out.setLength(0)
            val dataBytes = frames * 2 * 2
            out.writeBytes("RIFF"); out.writeIntLE(36 + dataBytes)
            out.writeBytes("WAVEfmt "); out.writeIntLE(16); out.writeShortLE(1)
            out.writeShortLE(2); out.writeIntLE(48_000); out.writeIntLE(192_000)
            out.writeShortLE(4); out.writeShortLE(16); out.writeBytes("data")
            out.writeIntLE(dataBytes)
            repeat(frames * 2) { out.writeShortLE(800) }
        }
    }
    private fun RandomAccessFile.writeIntLE(v: Int) {
        write(v and 255); write((v ushr 8) and 255); write((v ushr 16) and 255); write((v ushr 24) and 255)
    }
    private fun RandomAccessFile.writeShortLE(v: Int) { write(v and 255); write((v ushr 8) and 255) }
}
