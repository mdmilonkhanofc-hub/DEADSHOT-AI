package com.deadshot.ai.core.skills

import com.deadshot.ai.core.media.CreatorNarrationManifestLoader
import com.deadshot.ai.core.media.CreatorSoundDesignReceipt

import com.deadshot.ai.core.media.CreatorAudioMixTrack
import com.deadshot.ai.core.media.CreatorAudioRole
import com.deadshot.ai.core.media.CreatorPcmWavReader
import com.deadshot.ai.core.media.CreatorSoundtrackManifestLoader
import com.deadshot.ai.core.brain.BrainTask
import com.deadshot.ai.core.brain.SkillVerificationReceipt
import com.deadshot.ai.core.media.CreatorMp4PreviewPipeline
import com.deadshot.ai.core.media.CreatorPreviewArtifactStore
import com.deadshot.ai.core.media.CreatorTimelineProjectStore
import com.deadshot.ai.core.media.CreatorTimelineProjectCodec
import com.deadshot.ai.core.media.CreatorTimelineTrustContext
import com.deadshot.ai.core.media.CreatorTimelineValidator
import com.deadshot.ai.core.media.CreatorTrustedAssetLibrary
import com.deadshot.ai.core.media.CreatorResearchEvidenceLedger
import com.deadshot.ai.core.media.CreatorAndroidAssetFrameProvider
import kotlinx.coroutines.CancellationException
import java.io.File
import java.security.MessageDigest

/**
 * Real local video-editor adapter. It renders a 960p H.264/AAC review MP4
 * from the saved procedural timeline and verified narration. It never clears
 * claims/rights or performs final export/publication.
 */
class CreatorVideoEditorSkill(
    private val profile: ProfessionalSkillProfile,
    private val projectsRootDirectory: File,
    private val timelineStore: CreatorTimelineProjectStore,
    private val previewArtifactStore: CreatorPreviewArtifactStore,
    private val previewPipeline: CreatorMp4PreviewPipeline = CreatorMp4PreviewPipeline()
) : DeadshotSkill {
    override val id: String = profile.id
    override val displayName: String = profile.displayName

    override suspend fun execute(task: BrainTask): Result<String> = try {
        require(task.skillId == id) { "Task skill ID does not match the video-editor specialist." }
        val projectId = WORKFLOW_ID.find(task.instruction)?.groupValues?.get(1)
            ?: throw IllegalArgumentException("Creator workflow ID is missing from the video-editor task.")
        val project = timelineStore.load(projectId)
            ?: throw IllegalStateException("The editable Creator timeline has not been saved.")
        val narration = CreatorNarrationManifestLoader.loadLatest(projectsRootDirectory, projectId)
            ?: throw IllegalStateException("A hash-verified offline narration manifest is required before editing.")
        require(narration.narratorProfileId == project.primaryNarratorId) {
            "Narration voice identity differs from the saved timeline's primary narrator."
        }
        val assetLibrary = CreatorTrustedAssetLibrary(File(projectsRootDirectory, "$projectId/assets"))
        val trust = CreatorResearchEvidenceLedger(File(projectsRootDirectory, projectId))
            .timelineTrustContext(assetLibrary)
        val validation = CreatorTimelineValidator.validate(project, trust)
        require(validation.mayRenderPreview) {
            "Video preview is blocked: " + validation.blockers.joinToString { "${it.code}: ${it.message}" }
        }
        val previewsDirectory = File(projectsRootDirectory, "preview-approvals/$projectId/previews")
        if (!previewsDirectory.exists() && !previewsDirectory.mkdirs()) {
            throw IllegalStateException("Could not create the app-private review preview directory.")
        }
        val destination = File(previewsDirectory, "review-preview.mp4")
        val root = projectsRootDirectory.canonicalFile
        val master = File(root, "$projectId/generated/audio/narration-master.wav").canonicalFile
        require(master.toPath().startsWith(root.toPath())) {
            "Sound-design master escaped app-private project storage."
        }
        val soundtrackStems = CreatorSoundtrackManifestLoader.loadOwnerApprovedStems(root, projectId)
        var usesSoundDesignMaster = false
        val previewAudioTracks = if (master.isFile &&
            CreatorSoundDesignReceipt.verify(
                projectsRoot = root,
                projectId = projectId,
                inputTracks = narration.chunks + soundtrackStems,
                masteredOutput = master
            )
        ) {
            val format = CreatorPcmWavReader.inspect(master)
            require(format.sampleRate == 48_000 && format.channels == 2 && format.bitsPerSample == 16) {
                "Sound-design master must be 48 kHz stereo 16-bit PCM before AAC encoding."
            }
            usesSoundDesignMaster = true
            listOf(CreatorAudioMixTrack(master, CreatorAudioRole.NARRATION))
        } else {
            require(soundtrackStems.isEmpty()) {
                "Current soundtrack stems do not match a verified sound-design receipt. Run sound_designer again before video preview."
            }
            narration.chunks
        }
        val assetFrameProvider = CreatorAndroidAssetFrameProvider(assetLibrary)
        val artifact = try {
            previewPipeline.renderPreview(
                project = project,
                trust = trust,
                audioTracks = previewAudioTracks,
                destination = destination,
                assetFrameProvider = assetFrameProvider
            )
        } finally {
            assetFrameProvider.close()
        }
        val saved = previewArtifactStore.save(artifact)
        Result.success(
            buildString {
                appendLine("[REAL LOCAL REVIEW MP4 GENERATED]")
                appendLine("Project: $projectId")
                appendLine("Output: ${saved.file.absolutePath}")
                appendLine("Media: ${saved.width}x${saved.height} H.264 + AAC stereo")
                appendLine("Duration: ${saved.durationMillis} ms")
                appendLine("File bytes: ${saved.file.length()}")
                appendLine("SHA-256: ${saved.sha256}")
                appendLine("Timeline SHA-256: ${saved.timelineSha256}")
                appendLine("Visual source: hash-verified imported video assets where selected, plus built-in procedural scenes.")
                appendLine(if (usesSoundDesignMaster) {
                    "Audio source: verified sound-design master; ${soundtrackStems.size} owner-approved soundtrack stem(s) are included."
                } else {
                    "Audio source: hash-verified narration WAV chunks; no owner-approved soundtrack stems were present."
                })
                appendLine("Final export remains locked until the owner reviews this exact preview and all evidence/rights gates pass.")
                append("Preview metadata is encrypted and can be reloaded by the Preview/Export screen.")
            }
        )
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Result.failure(error)
    }

    /**
     * Independently reloads the encrypted preview manifest, checks the current timeline hash,
     * re-hashes the stored MP4 and re-probes its H.264/AAC media facts before issuing a receipt.
     * This verifies the review preview only; it is not owner approval or final-export QA.
     */
    override suspend fun verifyExecution(
        task: BrainTask,
        output: String
    ): SkillVerificationReceipt? {
        require(task.skillId == id) { "Verification task skill ID mismatch." }
        val projectId = OUTPUT_PROJECT.find(output)?.groupValues?.get(1)
            ?: return null
        val outputPath = OUTPUT_PATH.find(output)?.groupValues?.get(1)?.trim()
            ?: return null
        val outputSha = OUTPUT_SHA.find(output)?.groupValues?.get(1)?.lowercase()
            ?: return null
        val outputTimelineSha = OUTPUT_TIMELINE_SHA.find(output)?.groupValues?.get(1)?.lowercase()
            ?: return null
        val project = timelineStore.load(projectId) ?: return null
        val currentTimelineSha = sha256(CreatorTimelineProjectCodec.encode(project).toByteArray(Charsets.UTF_8))
        require(currentTimelineSha == outputTimelineSha) {
            "Creator timeline changed after the preview was generated."
        }
        // load() decrypts the manifest and independently checks path confinement, file digest,
        // codec, dimensions, duration and 48 kHz stereo audio facts.
        val persisted = previewArtifactStore.load(projectId, currentTimelineSha) ?: return null
        require(persisted.file.canonicalPath == File(outputPath).canonicalFile.path) {
            "Generated preview path does not match the encrypted saved manifest."
        }
        require(persisted.sha256.equals(outputSha, ignoreCase = true)) {
            "Generated preview checksum does not match the encrypted saved manifest."
        }
        return SkillVerificationReceipt.create(
            task = task,
            output = output,
            verifierId = "creator.preview-artifact-store-readback",
            verifierVersion = "1.0.0",
            artifactId = "$projectId:${persisted.sha256}",
            artifactSha256 = persisted.sha256,
            evidenceReference = "encrypted-preview-manifest:$projectId:${persisted.timelineSha256}:${persisted.sha256}"
        )
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

    private companion object {
        val WORKFLOW_ID = Regex("(?m)^WORKFLOW:[ \\t]*([A-Za-z0-9._-]{4,64})[ \\t]*$")
        val OUTPUT_PROJECT = Regex("(?m)^Project: ([A-Za-z0-9._-]{4,64})$")
        val OUTPUT_PATH = Regex("(?m)^Output: (.+)$")
        val OUTPUT_SHA = Regex("(?m)^SHA-256: ([a-fA-F0-9]{64})$")
        val OUTPUT_TIMELINE_SHA = Regex("(?m)^Timeline SHA-256: ([a-fA-F0-9]{64})$")
    }
}
