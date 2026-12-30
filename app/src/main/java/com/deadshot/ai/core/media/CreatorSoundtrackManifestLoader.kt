package com.deadshot.ai.core.media

import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

/**
 * Loads local soundtrack stems only after the owner supplies a private manifest
 * recording role, SHA-256, an explicit approval flag and a rights/provenance reference.
 * The reference is retained for later copyright review; it is not treated as legal clearance.
 */
object CreatorSoundtrackManifestLoader {
    internal fun hasConsistentStemLength(actualBytes: Long, declaredBytes: Long): Boolean =
        actualBytes > 0L && actualBytes == declaredBytes

    private val SHA256 = Regex("^[a-fA-F0-9]{64}$")
    private val STEM_PATH = Regex("^generated/audio/audio-stems/[A-Za-z0-9._-]{1,100}\\.wav$")
    private val RIGHTS_REFERENCE = Regex("^(https?://\\S{8,450}|owner-created:[A-Za-z0-9._:/-]{3,450}|public-domain:[A-Za-z0-9._:/-]{3,450}|licensed-purchase:[A-Za-z0-9._:/-]{3,450})$")
    private const val MAX_MANIFEST_BYTES = 256 * 1024L
    private const val MAX_STEMS = 24

    fun loadOwnerApprovedStems(
        projectsRoot: File,
        projectId: String,
        outputSampleRate: Int = 48_000
    ): List<CreatorAudioMixTrack> {
        require(projectId.matches(Regex("[A-Za-z0-9._-]{4,64}"))) { "Soundtrack project ID is invalid." }
        require(outputSampleRate in 8_000..96_000) { "Soundtrack output sample rate is unsupported." }
        val root = projectsRoot.canonicalFile
        val project = File(root, projectId).canonicalFile
        require(project.toPath().startsWith(root.toPath()) && project != root) {
            "Soundtrack project directory escaped app-private storage."
        }
        val audioDirectory = File(project, "generated/audio").canonicalFile
        require(audioDirectory.toPath().startsWith(project.toPath())) {
            "Soundtrack audio directory escaped the project."
        }
        val manifest = File(audioDirectory, "soundtrack-manifest.json").canonicalFile
        require(manifest.parentFile == audioDirectory) { "Soundtrack manifest escaped its expected directory." }
        if (!manifest.exists()) return emptyList()
        require(manifest.isFile && manifest.canRead() && manifest.length() in 1..MAX_MANIFEST_BYTES) {
            "Soundtrack manifest is unreadable, empty or oversized."
        }
        val json = JSONObject(manifest.readText(Charsets.UTF_8))
        require(json.getInt("schema_version") == 1 && json.getString("project_id") == projectId) {
            "Soundtrack manifest schema or project identity is invalid."
        }
        val stems = json.getJSONArray("stems")
        require(stems.length() <= MAX_STEMS) { "Soundtrack manifest contains too many stems." }
        val stemDirectory = File(audioDirectory, "audio-stems").canonicalFile
        require(stemDirectory.toPath().startsWith(audioDirectory.toPath())) {
            "Soundtrack stem directory escaped project storage."
        }
        val ids = mutableSetOf<String>()
        val paths = mutableSetOf<String>()
        return (0 until stems.length()).map { index ->
            val item = stems.getJSONObject(index)
            val id = item.getString("id")
            require(id.matches(Regex("[A-Za-z0-9._-]{3,64}")) && ids.add(id)) {
                "Soundtrack stem IDs must be valid and unique."
            }
            val relativePath = item.getString("path")
            require(STEM_PATH.matches(relativePath) && paths.add(relativePath)) {
                "Soundtrack stem path must be a unique WAV inside generated/audio/audio-stems."
            }
            val file = File(project, relativePath).canonicalFile
            require(file.parentFile == stemDirectory && file.isFile && file.canRead()) {
                "Soundtrack stem $id is missing or escaped the private stem directory."
            }
            require(hasConsistentStemLength(file.length(), item.getLong("size_bytes"))) {
                "Soundtrack stem $id is empty or has changed size."
            }
            val expectedHash = item.getString("sha256")
            require(SHA256.matches(expectedHash) && sha256(file).equals(expectedHash, ignoreCase = true)) {
                "Soundtrack stem $id failed its SHA-256 check."
            }
            require(item.optBoolean("owner_approved", false)) {
                "Soundtrack stem $id has not been explicitly owner-approved."
            }
            val rightsReference = item.getString("rights_reference").trim()
            require(RIGHTS_REFERENCE.matches(rightsReference)) {
                "Soundtrack stem $id needs an attributable rights/provenance reference."
            }
            val role = runCatching { CreatorAudioRole.valueOf(item.getString("role")) }
                .getOrElse { throw IllegalArgumentException("Soundtrack stem $id has an unsupported audio role.") }
            require(role in setOf(CreatorAudioRole.MUSIC, CreatorAudioRole.AMBIENCE, CreatorAudioRole.SOUND_EFFECT)) {
                "Narration cannot be imported as an external soundtrack stem."
            }
            CreatorPcmWavReader.inspect(file) // validates linear 16-bit PCM, channels and sample rate
            val startFrame = item.optLong("start_frame", 0L)
            val gain = item.optDouble("gain", 1.0).toFloat()
            val fadeIn = item.optLong("fade_in_frames", 0L)
            val fadeOut = item.optLong("fade_out_frames", 0L)
            val maxDuration = if (item.has("max_duration_frames") && !item.isNull("max_duration_frames")) {
                item.getLong("max_duration_frames")
            } else null
            val maxFrames = outputSampleRate.toLong() * 60L * 60L
            require(startFrame in 0L..maxFrames && gain.isFinite() && gain in 0f..4f &&
                fadeIn in 0L..(outputSampleRate.toLong() * 600L) &&
                fadeOut in 0L..(outputSampleRate.toLong() * 600L) &&
                (maxDuration == null || maxDuration in 1L..maxFrames)
            ) { "Soundtrack stem $id has invalid timeline timing, gain or fade settings." }
            CreatorAudioMixTrack(
                file = file,
                role = role,
                startFrame = startFrame,
                gain = gain,
                fadeInFrames = fadeIn,
                fadeOutFrames = fadeOut,
                maxDurationFrames = maxDuration
            )
        }
    }

    private fun sha256(file: File): String = FileInputStream(file).use { input ->
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }
}
