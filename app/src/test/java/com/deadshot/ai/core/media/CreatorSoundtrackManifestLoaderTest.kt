package com.deadshot.ai.core.media

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest

class CreatorSoundtrackManifestLoaderTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun acceptsStemLengthsAboveFormerOneGiBApplicationCeiling() {
        val largerThanFormerLimit = 1_073_741_825L
        assertTrue(
            CreatorSoundtrackManifestLoader.hasConsistentStemLength(
                largerThanFormerLimit,
                largerThanFormerLimit
            )
        )
        assertFalse(CreatorSoundtrackManifestLoader.hasConsistentStemLength(0L, 0L))
        assertFalse(CreatorSoundtrackManifestLoader.hasConsistentStemLength(largerThanFormerLimit, largerThanFormerLimit - 1L))
    }

    @Test
    fun loadsOnlyOwnerApprovedHashVerifiedPcmStems() {
        val root = temporary.newFolder("projects")
        val audio = File(root, "sound-test-001/generated/audio").also { assertTrue(it.mkdirs()) }
        val stemDir = File(audio, "audio-stems").also { assertTrue(it.mkdirs()) }
        val music = File(stemDir, "music.wav").also(::writeWave)
        val manifest = JSONObject()
            .put("schema_version", 1)
            .put("project_id", "sound-test-001")
            .put("stems", JSONArray().put(stem(music)))
        File(audio, "soundtrack-manifest.json").writeText(manifest.toString(), Charsets.UTF_8)

        val loaded = CreatorSoundtrackManifestLoader.loadOwnerApprovedStems(root, "sound-test-001")
        assertEquals(1, loaded.size)
        assertEquals(CreatorAudioRole.MUSIC, loaded.single().role)
        assertEquals(0.25f, loaded.single().gain, 0.0001f)
    }

    @Test
    fun rejectsTamperedAudioAndMissingOwnerApproval() {
        val root = temporary.newFolder("projects")
        val audio = File(root, "sound-test-001/generated/audio").also { assertTrue(it.mkdirs()) }
        val stemDir = File(audio, "audio-stems").also { assertTrue(it.mkdirs()) }
        val music = File(stemDir, "music.wav").also(::writeWave)
        val entry = stem(music)
        val manifest = JSONObject()
            .put("schema_version", 1).put("project_id", "sound-test-001")
            .put("stems", JSONArray().put(entry))
        File(audio, "soundtrack-manifest.json").writeText(manifest.toString(), Charsets.UTF_8)

        music.appendBytes(byteArrayOf(0x01))
        assertThrows(IllegalArgumentException::class.java) {
            CreatorSoundtrackManifestLoader.loadOwnerApprovedStems(root, "sound-test-001")
        }
        writeWave(music)
        entry.put("owner_approved", false).put("size_bytes", music.length()).put("sha256", sha256(music))
        File(audio, "soundtrack-manifest.json").writeText(manifest.toString(), Charsets.UTF_8)
        assertThrows(IllegalArgumentException::class.java) {
            CreatorSoundtrackManifestLoader.loadOwnerApprovedStems(root, "sound-test-001")
        }
    }

    private fun stem(file: File) = JSONObject()
        .put("id", "music-bed-01").put("path", "generated/audio/audio-stems/music.wav")
        .put("role", "MUSIC").put("size_bytes", file.length()).put("sha256", sha256(file))
        .put("owner_approved", true).put("rights_reference", "owner-created:original-music-bed")
        .put("start_frame", 0).put("gain", 0.25).put("fade_in_frames", 100)
        .put("fade_out_frames", 100).put("max_duration_frames", 48_000)

    private fun sha256(file: File): String =
        MessageDigest.getInstance("SHA-256").digest(file.readBytes())
            .joinToString("") { "%02x".format(it) }

    private fun writeWave(file: File) {
        val samples = ShortArray(8_000) { 800 }
        RandomAccessFile(file, "rw").use { out ->
            out.setLength(0)
            out.writeBytes("RIFF"); out.writeIntLE(36 + samples.size * 2)
            out.writeBytes("WAVEfmt "); out.writeIntLE(16); out.writeShortLE(1)
            out.writeShortLE(1); out.writeIntLE(8_000); out.writeIntLE(16_000)
            out.writeShortLE(2); out.writeShortLE(16); out.writeBytes("data")
            out.writeIntLE(samples.size * 2); samples.forEach { out.writeShortLE(it.toInt()) }
        }
    }
    private fun RandomAccessFile.writeIntLE(v: Int) {
        write(v and 255); write((v ushr 8) and 255); write((v ushr 16) and 255); write((v ushr 24) and 255)
    }
    private fun RandomAccessFile.writeShortLE(v: Int) { write(v and 255); write((v ushr 8) and 255) }
}
