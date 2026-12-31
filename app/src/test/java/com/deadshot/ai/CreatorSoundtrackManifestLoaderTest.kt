package com.deadshot.ai

import com.deadshot.ai.core.media.CreatorAudioRole
import com.deadshot.ai.core.media.CreatorSoundtrackManifestLoader
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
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
    fun loadsOnlyOwnerApprovedHashVerifiedWavStems() {
        val root = temporary.newFolder("creator-projects")
        val audio = File(root, "audio-test01/generated/audio").also { assertTrue(it.mkdirs()) }
        val stems = File(audio, "audio-stems").also { assertTrue(it.mkdirs()) }
        val music = File(stems, "music.wav")
        writeWave(music)
        val manifest = JSONObject()
            .put("schema_version", 1)
            .put("project_id", "audio-test01")
            .put("stems", JSONArray().put(stem(music, "generated/audio/audio-stems/music.wav")))
        File(audio, "soundtrack-manifest.json").writeText(manifest.toString(), Charsets.UTF_8)

        val loaded = CreatorSoundtrackManifestLoader.loadOwnerApprovedStems(root, "audio-test01")
        assertEquals(1, loaded.size)
        assertEquals(CreatorAudioRole.MUSIC, loaded.single().role)
        assertEquals(0.25f, loaded.single().gain, 0.0001f)
    }

    @Test
    fun rejectsPathTraversalAndStemsWithoutOwnerApproval() {
        val root = temporary.newFolder("creator-projects")
        val audio = File(root, "audio-test01/generated/audio").also { assertTrue(it.mkdirs()) }
        val stems = File(audio, "audio-stems").also { assertTrue(it.mkdirs()) }
        val music = File(stems, "music.wav")
        writeWave(music)

        val pathManifest = JSONObject()
            .put("schema_version", 1).put("project_id", "audio-test01")
            .put("stems", JSONArray().put(stem(music, "../outside.wav")))
        File(audio, "soundtrack-manifest.json").writeText(pathManifest.toString(), Charsets.UTF_8)
        assertThrows(IllegalArgumentException::class.java) {
            CreatorSoundtrackManifestLoader.loadOwnerApprovedStems(root, "audio-test01")
        }

        val approvalManifest = JSONObject()
            .put("schema_version", 1).put("project_id", "audio-test01")
            .put("stems", JSONArray().put(stem(music, "generated/audio/audio-stems/music.wav").put("owner_approved", false)))
        File(audio, "soundtrack-manifest.json").writeText(approvalManifest.toString(), Charsets.UTF_8)
        assertThrows(IllegalArgumentException::class.java) {
            CreatorSoundtrackManifestLoader.loadOwnerApprovedStems(root, "audio-test01")
        }
    }

    private fun stem(file: File, path: String) = JSONObject()
        .put("id", "music-bed-01").put("path", path).put("role", "MUSIC")
        .put("size_bytes", file.length()).put("sha256", sha256(file))
        .put("owner_approved", true).put("rights_reference", "owner-created:original-music-bed")
        .put("start_frame", 0).put("gain", 0.25).put("fade_in_frames", 100)
        .put("fade_out_frames", 100).put("max_duration_frames", 48_000)

    private fun sha256(file: File): String =
        MessageDigest.getInstance("SHA-256").digest(file.readBytes())
            .joinToString("") { "%02x".format(it) }

    private fun writeWave(file: File) {
        val samples = ShortArray(8_000) { 800 }
        RandomAccessFile(file, "rw").use { out ->
            out.writeBytes("RIFF"); out.writeIntLE(36 + samples.size * 2)
            out.writeBytes("WAVEfmt "); out.writeIntLE(16); out.writeShortLE(1)
            out.writeShortLE(1); out.writeIntLE(8_000); out.writeIntLE(16_000)
            out.writeShortLE(2); out.writeShortLE(16); out.writeBytes("data")
            out.writeIntLE(samples.size * 2); samples.forEach { out.writeShortLE(it.toInt()) }
        }
    }

    private fun RandomAccessFile.writeIntLE(value: Int) {
        write(value and 0xff); write((value ushr 8) and 0xff)
        write((value ushr 16) and 0xff); write((value ushr 24) and 0xff)
    }
    private fun RandomAccessFile.writeShortLE(value: Int) {
        write(value and 0xff); write((value ushr 8) and 0xff)
    }
}
