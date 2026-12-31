package com.deadshot.ai.core.skills

import com.deadshot.ai.core.brain.BrainTask
import com.deadshot.ai.core.brain.SkillVerificationReceipt
import com.deadshot.ai.core.media.CreatorPreviewApprovalStore
import com.deadshot.ai.core.media.CreatorResearchEvidenceLedger
import com.deadshot.ai.core.media.CreatorTimelineProject
import com.deadshot.ai.core.media.CreatorTimelineProjectCodec
import com.deadshot.ai.core.media.CreatorTimelineProjectStore
import com.deadshot.ai.core.media.CreatorTimelineValidator
import com.deadshot.ai.core.media.CreatorTimelineTrustContext
import com.deadshot.ai.core.media.CreatorTrustedAssetLibrary
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.roundToLong

/**
 * Inspect/apply backend for Motion Studio's frame-based visual timeline.
 * Edits are optimistic-locked, constrained to narration beats, revalidated,
 * encrypted/versioned and invalidate any previously approved preview.
 */
class CreatorTimelineEditorSkill(
    private val profile: ProfessionalSkillProfile,
    private val projectsRootDirectory: File,
    private val timelineStore: CreatorTimelineProjectStore,
    private val previewApprovalStore: CreatorPreviewApprovalStore,
    private val previewArtifactStore: com.deadshot.ai.core.media.CreatorPreviewArtifactStore
) : DeadshotSkill {
    override val id: String = profile.id
    override val displayName: String = profile.displayName

    override suspend fun execute(task: BrainTask): Result<String> = try {
        currentCoroutineContext().ensureActive()
        require(task.skillId == id) { "Timeline editor received a task for a different skill." }
        val projectId = PROJECT_ID.find(task.instruction)?.groupValues?.get(1)
            ?: throw IllegalArgumentException("WORKFLOW must contain a safe Creator project ID.")
        val operation = OPERATION.find(task.instruction)?.groupValues?.get(1)
            ?: throw IllegalArgumentException("TIMELINE_OPERATION must be inspect, apply, or approve_preview.")
        val project = requireNotNull(timelineStore.load(projectId)) {
            "Encrypted timeline does not exist for project $projectId."
        }
        currentCoroutineContext().ensureActive()
        val currentHash = sha256(CreatorTimelineProjectCodec.encode(project))
        val output = when (operation) {
            "inspect" -> inspect(project, currentHash)
            "apply" -> apply(task.instruction, project, currentHash)
            "approve_preview" -> approvePreview(task, projectId, currentHash, task.instruction)
            else -> error("Unsupported timeline operation.")
        }
        Result.success(output)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Result.failure(error)
    }

    override suspend fun verifyExecution(task: BrainTask, output: String): SkillVerificationReceipt? {
        val projectId = PROJECT_ID.find(task.instruction)?.groupValues?.get(1) ?: return null
        val operation = OPERATION.find(task.instruction)?.groupValues?.get(1) ?: return null
        val project = timelineStore.load(projectId) ?: return null
        val timelineHash = sha256(CreatorTimelineProjectCodec.encode(project))
        val reportedHash = HASH_LINE.find(output)?.groupValues?.get(1) ?: return null
        if (!timelineHash.equals(reportedHash, ignoreCase = true)) return null
        val approval = previewApprovalStore.load(projectId)
        val approvedPreviewHash = if (operation == "approve_preview") {
            val reportedPreviewHash = PREVIEW_HASH_LINE.find(output)?.groupValues?.get(1) ?: return null
            if (approval?.ownerConfirmed != true ||
                !approval.timelineSha256.equals(timelineHash, ignoreCase = true) ||
                !approval.previewSha256.equals(reportedPreviewHash, ignoreCase = true)
            ) return null
            reportedPreviewHash
        } else null
        if (operation == "apply" && approval?.timelineSha256?.equals(timelineHash, ignoreCase = true) == true) {
            return null
        }
        val isApprovalReceipt = approvedPreviewHash != null
        return SkillVerificationReceipt.create(
            task = task,
            output = output,
            verifierId = if (isApprovalReceipt) "creator.preview.owner-approved-receipt-reopen" else "creator_timeline_editor_store_reopen",
            verifierVersion = "1.0.0",
            artifactId = if (isApprovalReceipt) "$projectId:preview:$approvedPreviewHash" else "timeline:$projectId",
            artifactSha256 = approvedPreviewHash ?: timelineHash,
            evidenceReference = if (isApprovalReceipt) {
                "owner-review:creator-preview:$projectId:$timelineHash:$approvedPreviewHash"
            } else "encrypted-timeline:$projectId:$timelineHash"
        )
    }

    private fun inspect(project: CreatorTimelineProject, hash: String): String = buildString {
        appendLine("Timeline operation: inspect")
        appendLine("Project: ${project.id} · ${project.title}")
        appendLine("Timeline SHA-256: $hash")
        val fps = project.canvas.frameRateNumerator.toDouble() / project.canvas.frameRateDenominator.toDouble()
        appendLine("Canvas: ${project.canvas.width}×${project.canvas.height} · ${fps} fps · ${project.durationFrames} frames")
        appendLine("Editable visual clips:")
        project.clips.filter { it.track.isVisual }.forEach { clip ->
            appendLine(
                "${clip.id} | start_seconds=${clip.startFrame / fps} | duration_seconds=${clip.durationFrames / fps} | " +
                    "track=${clip.track.name} | treatment=${clip.visualTreatment?.name} | beats=${clip.beatIds.joinToString(",")}"
            )
        }
        appendLine("Use TIMELINE_OPERATION: apply with TIMELINE_EDITS_JSON, or approve_preview with exact preview/timeline hashes after explicit host approval.")
    }

    /**
     * Persists owner approval only after the host has approved this exact task payload.
     * The supplied timeline and preview hashes bind approval to the reviewed artefact.
     */
    private fun approvePreview(
        task: BrainTask,
        projectId: String,
        currentHash: String,
        instruction: String
    ): String {
        require(task.ownerApproved) {
            "Preview approval is locked: the host must obtain explicit owner confirmation for this exact task."
        }
        val expectedTimeline = EXPECTED_HASH.find(instruction)?.groupValues?.get(1)
            ?: throw IllegalArgumentException("approve_preview requires EXPECTED_TIMELINE_SHA256.")
        require(expectedTimeline.equals(currentHash, ignoreCase = true)) {
            "Timeline changed after preview review. Inspect and render a new preview before approval."
        }
        val expectedPreview = EXPECTED_PREVIEW_HASH.find(instruction)?.groupValues?.get(1)
            ?: throw IllegalArgumentException("approve_preview requires EXPECTED_PREVIEW_SHA256.")
        val preview = requireNotNull(previewArtifactStore.load(projectId, currentHash)) {
            "No verified preview manifest exists for the current timeline."
        }
        require(preview.sha256.equals(expectedPreview, ignoreCase = true)) {
            "The preview hash differs from the exact artefact the owner reviewed."
        }
        val saved = previewApprovalStore.save(preview.approveByOwner())
        return buildString {
            appendLine("Timeline operation: approve_preview")
            appendLine("Project: $projectId")
            appendLine("Timeline SHA-256: $currentHash")
            appendLine("Preview SHA-256: ${saved.previewSha256}")
            appendLine("Owner confirmation: VERIFIED by host-approved task payload.")
            appendLine("Approval receipt: encrypted and saved.")
        }
    }

    private suspend fun apply(instruction: String, project: CreatorTimelineProject, currentHash: String): String {
        val expectedHash = EXPECTED_HASH.find(instruction)?.groupValues?.get(1)
            ?: throw IllegalArgumentException("TIMELINE_OPERATION apply requires EXPECTED_TIMELINE_SHA256.")
        require(expectedHash.equals(currentHash, ignoreCase = true)) {
            "Timeline changed since inspection. Run TIMELINE_OPERATION inspect again and retry against the new SHA-256."
        }
        val jsonText = EDITS_JSON.find(instruction)?.groupValues?.get(1)
            ?: throw IllegalArgumentException("TIMELINE_EDITS_JSON is required for apply.")
        require(jsonText.length <= MAX_EDITS_JSON_CHARS) { "Timeline edit request is oversized." }
        val json = JSONObject(jsonText)
        require(json.getInt("schema_version") == 1) { "Unsupported timeline edit request schema." }
        val edits = json.getJSONArray("edits")
        require(edits.length() in 1..MAX_EDITS) { "Provide 1-$MAX_EDITS visual clip edits." }
        val byId = project.clips.associateBy { it.id }
        val editedIds = mutableSetOf<String>()
        val fps = project.canvas.frameRateNumerator.toDouble() / project.canvas.frameRateDenominator.toDouble()
        val updatedClips = project.clips.toMutableList()
        val changes = mutableListOf<String>()
        for (index in 0 until edits.length()) {
            val edit = edits.getJSONObject(index)
            val clipId = edit.getString("clip_id")
            require(clipId.length in 1..80 && editedIds.add(clipId)) {
                "Clip IDs in one edit request must be valid and unique."
            }
            val clip = byId[clipId] ?: throw IllegalArgumentException("Timeline clip '$clipId' does not exist.")
            require(clip.track.isVisual) { "Only visual clips can be moved or trimmed; verified narration/audio stays unchanged." }
            val startSeconds = edit.getDouble("start_seconds")
            val durationSeconds = edit.getDouble("duration_seconds")
            require(startSeconds.isFinite() && startSeconds >= 0.0 &&
                durationSeconds.isFinite() && durationSeconds > 0.0
            ) { "Clip timing values must be finite, with start >= 0 and duration > 0." }
            val start = (startSeconds * fps).roundToLong()
            val duration = (durationSeconds * fps).roundToLong()
            require(duration in 1..project.durationFrames) { "Clip duration is outside the project frame range." }
            val end = Math.addExact(start, duration)
            require(start >= 0L && end <= project.durationFrames) {
                "Edited visual clip must stay within the project duration."
            }
            val linkedBeats = project.narrationBeats.filter { it.id in clip.beatIds }
            if (linkedBeats.isNotEmpty()) {
                val beatStart = linkedBeats.minOf { it.startFrame }
                val beatEnd = linkedBeats.maxOf { Math.addExact(it.startFrame, it.durationFrames) }
                require(start >= beatStart && end <= beatEnd) {
                    "Edited clip '$clipId' must remain inside its linked narration beat range."
                }
            }
            val at = updatedClips.indexOfFirst { it.id == clipId }
            updatedClips[at] = clip.copy(startFrame = start, durationFrames = duration)
            changes += "$clipId: ${clip.startFrame}+${clip.durationFrames} → $start+$duration frames"
        }
        val updated = project.copy(clips = updatedClips)
        val trust = timelineTrust(project.id)
        val validation = CreatorTimelineValidator.validate(updated, trust)
        require(validation.blockers.isEmpty()) {
            "Edited timeline is blocked: " + validation.blockers.joinToString { "${it.code}(${it.subjectId})" }
        }
        currentCoroutineContext().ensureActive()
        // Persist the new timeline revision and invalidate the prior preview approval
        // as one non-cancellable local commit, so Stop cannot leave a stale approval
        // attached to a partially committed edit.
        val newHash = withContext(NonCancellable) {
            val savedHash = timelineStore.save(updated)
            previewApprovalStore.revoke(project.id)
            savedHash
        }
        return buildString {
            appendLine("Timeline operation: apply")
            appendLine("Project: ${project.id}")
            appendLine("Previous timeline SHA-256: $currentHash")
            appendLine("Timeline SHA-256: $newHash")
            appendLine("Encrypted versioned timeline saved.")
            appendLine("Prior preview approval revoked; previous preview hash no longer matches this revision.")
            appendLine("Changed visual clips:")
            changes.forEach(::appendLine)
            appendLine("Validation warnings: ${validation.warnings.size}; no validation blockers remain.")
        }
    }

    private fun timelineTrust(projectId: String): CreatorTimelineTrustContext {
        val projectDirectory = File(projectsRootDirectory, projectId)
        val library = CreatorTrustedAssetLibrary(File(projectDirectory, "assets"))
        return CreatorResearchEvidenceLedger(projectDirectory).timelineTrustContext(library)
    }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private companion object {
        const val MAX_EDITS = 128
        const val MAX_EDITS_JSON_CHARS = 64 * 1024
        val PROJECT_ID = Regex("(?m)^WORKFLOW:\\s*([A-Za-z0-9._-]{4,64})\\s*$")
        val OPERATION = Regex("(?m)^TIMELINE_OPERATION:\\s*(inspect|apply|approve_preview)\\s*$")
        val EXPECTED_HASH = Regex("(?m)^EXPECTED_TIMELINE_SHA256:\\s*([a-fA-F0-9]{64})\\s*$")
        val EXPECTED_PREVIEW_HASH = Regex("(?m)^EXPECTED_PREVIEW_SHA256:\\s*([a-fA-F0-9]{64})\\s*$")
        val HASH_LINE = Regex("(?m)^Timeline SHA-256:\\s*([a-fA-F0-9]{64})\\s*$")
        val PREVIEW_HASH_LINE = Regex("(?m)^Preview SHA-256:\\s*([a-fA-F0-9]{64})\\s*$")
        val EDITS_JSON = Regex("(?sm)^.*?^TIMELINE_EDITS_JSON:\\s*(\\{.*\\})\\s*$")
    }
}
