package com.deadshot.ai.core.media

import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/**
 * Binds a rendered sound-design master to the exact ordered input WAV tracks,
 * current soundtrack manifest and master bytes. A stale master cannot silently
 * survive an updated stem manifest or changed narration WAV.
 */
object CreatorSoundDesignReceipt {
    private const val RECEIPT_FILE = "sound-design-receipt.json"
    private const val MAX_RECEIPT_BYTES = 16 * 1024L

    fun issue(
        projectsRoot: File,
        projectId: String,
        inputTracks: List<CreatorAudioMixTrack>,
        masteredOutput: File
    ) {
        val root = projectsRoot.canonicalFile
        val project = File(root, projectId).canonicalFile
        require(project.toPath().startsWith(root.toPath()) && project != root) {
            "Sound-design project escaped private storage."
        }
        require(inputTracks.isNotEmpty() && inputTracks.size <= 64) {
            "Sound-design receipt requires 1-64 verified input tracks."
        }
        val master = masteredOutput.canonicalFile
        val audioDirectory = File(project, "generated/audio").canonicalFile
        require(audioDirectory.toPath().startsWith(project.toPath()) && master.parentFile == audioDirectory) {
            "Sound-design master must remain inside the project's private audio directory."
        }
        require(master.isFile && master.length() >= 44L) { "Sound-design master is missing or incomplete." }
        val format = CreatorPcmWavReader.inspect(master)
        require(format.sampleRate == 48_000 && format.channels == 2 && format.bitsPerSample == 16) {
            "Sound-design master must be 48 kHz stereo 16-bit PCM."
        }
        val json = JSONObject()
            .put("schema_version", 1)
            .put("project_id", projectId)
            .put("master_sha256", sha256(master))
            .put("input_fingerprint", fingerprint(inputTracks, project))
            .put("soundtrack_manifest_sha256", manifestSha256(project))
            .put("created_at_epoch_ms", System.currentTimeMillis())
            .toString()
        require(json.length <= MAX_RECEIPT_BYTES) { "Sound-design receipt is oversized." }
        val receiptFile = File(audioDirectory, RECEIPT_FILE)
        val temp = File.createTempFile(".sound-design-receipt.", ".tmp", audioDirectory)
        try {
            FileOutputStream(temp).use { output ->
                output.write(json.toByteArray(Charsets.UTF_8))
                output.flush()
                output.fd.sync()
            }
            try {
                Files.move(temp.toPath(), receiptFile.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: Exception) {
                Files.move(temp.toPath(), receiptFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            temp.delete()
        }
    }

    fun verify(
        projectsRoot: File,
        projectId: String,
        inputTracks: List<CreatorAudioMixTrack>,
        masteredOutput: File
    ): Boolean = runCatching {
        val root = projectsRoot.canonicalFile
        val project = File(root, projectId).canonicalFile
        require(project.toPath().startsWith(root.toPath()) && project != root)
        val audioDirectory = File(project, "generated/audio").canonicalFile
        require(audioDirectory.toPath().startsWith(project.toPath()))
        val master = masteredOutput.canonicalFile
        require(master.parentFile == audioDirectory && master.isFile)
        val receipt = File(audioDirectory, RECEIPT_FILE)
        require(receipt.parentFile == audioDirectory && receipt.isFile &&
            receipt.length() in 1..MAX_RECEIPT_BYTES)
        val json = JSONObject(receipt.readText(Charsets.UTF_8))
        json.getInt("schema_version") == 1 &&
            json.getString("project_id") == projectId &&
            json.getString("master_sha256").equals(sha256(master), ignoreCase = true) &&
            json.getString("input_fingerprint").equals(fingerprint(inputTracks, project), ignoreCase = true) &&
            json.getString("soundtrack_manifest_sha256").equals(manifestSha256(project), ignoreCase = true)
    }.getOrDefault(false)

    private fun fingerprint(tracks: List<CreatorAudioMixTrack>, project: File): String {
        require(tracks.isNotEmpty() && tracks.size <= 64)
        val canonical = tracks.map { track ->
            val file = track.file.canonicalFile
            require(file.toPath().startsWith(project.toPath()) && file.isFile && file.canRead()) {
                "Sound-design input must remain inside private project storage."
            }
            listOf(
                file.name, sha256(file), track.role.name, track.startFrame.toString(),
                track.gain.toString(), track.fadeInFrames.toString(),
                track.fadeOutFrames.toString(), track.maxDurationFrames?.toString().orEmpty()
            ).joinToString(":")
        }.joinToString("\n")
        return sha256(canonical.toByteArray(Charsets.UTF_8))
    }

    private fun manifestSha256(project: File): String {
        val file = File(project, "generated/audio/soundtrack-manifest.json").canonicalFile
        val audioDirectory = File(project, "generated/audio").canonicalFile
        require(file.parentFile == audioDirectory && audioDirectory.toPath().startsWith(project.toPath()))
        if (!file.exists()) return sha256("NO_SOUNDTRACK_MANIFEST".toByteArray(Charsets.UTF_8))
        require(file.isFile && file.canRead() && file.length() in 1..(256 * 1024L)) {
            "Soundtrack manifest is missing, unreadable or oversized."
        }
        return sha256(file)
    }

    private fun sha256(file: File): String = file.inputStream().use { input ->
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
}
