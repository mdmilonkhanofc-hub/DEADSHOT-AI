package com.deadshot.ai.core.skills

import com.deadshot.ai.core.brain.BrainTask
import com.deadshot.ai.core.media.CreatorNarrationBeat
import com.deadshot.ai.core.media.CreatorNarrationRole
import com.deadshot.ai.core.media.CreatorPreviewApprovalStore
import com.deadshot.ai.core.media.CreatorPreviewArtifactStore
import com.deadshot.ai.core.media.CreatorTimelineCanvas
import com.deadshot.ai.core.media.CreatorTimelineClip
import com.deadshot.ai.core.media.CreatorTimelineProject
import com.deadshot.ai.core.media.CreatorTimelineProjectCodec
import com.deadshot.ai.core.media.CreatorTimelineProjectStore
import com.deadshot.ai.core.media.CreatorTimelineTrack
import com.deadshot.ai.core.media.CreatorVisualTreatment
import com.deadshot.ai.core.workflow.CreatorProjectDataProtector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlinx.coroutines.runBlocking

class CreatorTimelineEditorSkillTest {
    @get:Rule val temporary = TemporaryFolder()

    private val protector = object : CreatorProjectDataProtector {
        override fun encrypt(plaintext: ByteArray): ByteArray = plaintext
        override fun decrypt(ciphertext: ByteArray): ByteArray = ciphertext
    }

    @Test
    fun inspectThenApplyCreatesEncryptedRevisionAndNewTimelineHash() = runBlocking {
        val root = temporary.newFolder("creator-projects")
        val store = CreatorTimelineProjectStore(root, protector)
        val approval = CreatorPreviewApprovalStore(root, protector)
        val project = sampleProject()
        val oldHash = store.save(project)
        val skill = skill(root, store, approval)
        val inspectTask = BrainTask(
            id = "timeline-inspect",
            instruction = "WORKFLOW: project-edit-001\nTIMELINE_OPERATION: inspect",
            skillId = "creator_timeline_editor"
        )
        val inspection = skill.execute(inspectTask).getOrThrow()
        assertTrue(inspection.contains("Timeline SHA-256: $oldHash"))
        assertTrue(inspection.contains("visual-1"))

        val applyTask = BrainTask(
            id = "timeline-apply",
            instruction = "WORKFLOW: project-edit-001\nTIMELINE_OPERATION: apply\n" +
                "EXPECTED_TIMELINE_SHA256: $oldHash\n" +
                """TIMELINE_EDITS_JSON: {"schema_version":1,"edits":[{"clip_id":"visual-1","start_seconds":1.0,"duration_seconds":2.0}]}""",
            skillId = "creator_timeline_editor"
        )
        val output = skill.execute(applyTask).getOrThrow()
        val updated = store.load(project.id)!!
        assertEquals(30L, updated.clips.first { it.id == "visual-1" }.startFrame)
        assertEquals(60L, updated.clips.first { it.id == "visual-1" }.durationFrames)
        assertTrue(output.contains("Encrypted versioned timeline saved."))
        assertTrue(output.contains("Prior preview approval revoked"))
        assertTrue(store.listVersions(project.id).isNotEmpty())
        assertTrue(skill.verifyExecution(applyTask, output) != null)
    }

    @Test
    fun applyRejectsStaleInspectionHashAndAudioClipEdits() = runBlocking {
        val root = temporary.newFolder("creator-projects")
        val store = CreatorTimelineProjectStore(root, protector)
        val approval = CreatorPreviewApprovalStore(root, protector)
        val project = sampleProject()
        val hash = store.save(project)
        val skill = skill(root, store, approval)
        val staleTask = BrainTask(
            id = "stale-edit",
            instruction = "WORKFLOW: project-edit-001\nTIMELINE_OPERATION: apply\n" +
                "EXPECTED_TIMELINE_SHA256: ${"0".repeat(64)}\n" +
                """TIMELINE_EDITS_JSON: {"schema_version":1,"edits":[{"clip_id":"visual-1","start_seconds":0.5,"duration_seconds":2.0}]}""",
            skillId = "creator_timeline_editor"
        )
        assertTrue(skill.execute(staleTask).isFailure)

        val audioTask = staleTask.copy(
            id = "audio-edit",
            instruction = "WORKFLOW: project-edit-001\nTIMELINE_OPERATION: apply\n" +
                "EXPECTED_TIMELINE_SHA256: $hash\n" +
                """TIMELINE_EDITS_JSON: {"schema_version":1,"edits":[{"clip_id":"narration-1","start_seconds":0.5,"duration_seconds":2.0}]}"""
        )
        assertTrue(skill.execute(audioTask).isFailure)
        assertEquals(project, store.load(project.id))
    }

    @Test
    fun previewApprovalRequiresHostConfirmedExactTaskBeforeSavingReceipt() = runBlocking {
        val root = temporary.newFolder("creator-preview-approval")
        val store = CreatorTimelineProjectStore(root, protector)
        val approval = CreatorPreviewApprovalStore(root, protector)
        val project = sampleProject()
        val timelineHash = store.save(project)
        val skill = skill(root, store, approval)
        val task = BrainTask(
            id = "preview-approval-without-owner",
            instruction = "WORKFLOW: project-edit-001\\nTIMELINE_OPERATION: approve_preview\\n" +
                "EXPECTED_TIMELINE_SHA256: $timelineHash\\n" +
                "EXPECTED_PREVIEW_SHA256: ${"0".repeat(64)}",
            skillId = "creator_timeline_editor",
            requiresApproval = true,
            ownerApproved = false
        )

        assertTrue(skill.execute(task).isFailure)
        assertEquals(null, approval.load(project.id))
    }

    private fun skill(root: java.io.File, store: CreatorTimelineProjectStore, approval: CreatorPreviewApprovalStore) =
        CreatorTimelineEditorSkill(
            profile = ProfessionalSkillProfile(
                "creator_timeline_editor", "Timeline Editor", "test",
                listOf("timeline"), listOf("timeline"),
                listOf(SkillQualityGate("revision", "revision"))
            ),
            projectsRootDirectory = root,
            timelineStore = store,
            previewApprovalStore = approval,
            previewArtifactStore = CreatorPreviewArtifactStore(root, protector)
        )

    private fun sampleProject() = CreatorTimelineProject(
        id = "project-edit-001",
        title = "Timeline editing test",
        canvas = CreatorTimelineCanvas(1920, 1080),
        durationFrames = 120,
        primaryNarratorId = "voice-primary",
        narrationBeats = listOf(CreatorNarrationBeat("beat-1", 0, 120)),
        assets = emptyList(),
        clips = listOf(
            CreatorTimelineClip(
                id = "narration-1",
                track = CreatorTimelineTrack.NARRATION,
                startFrame = 0,
                durationFrames = 120,
                beatIds = listOf("beat-1"),
                voiceProfileId = "voice-primary",
                narrationRole = CreatorNarrationRole.PRIMARY
            ),
            CreatorTimelineClip(
                id = "visual-backdrop",
                track = CreatorTimelineTrack.GRAPHICS,
                startFrame = 0,
                durationFrames = 120,
                beatIds = listOf("beat-1"),
                visualTreatment = CreatorVisualTreatment.ANIMATED_GRAPHIC,
                motionDescription = "A supporting background remains visible."
            ),
            CreatorTimelineClip(
                id = "visual-1",
                track = CreatorTimelineTrack.GRAPHICS,
                startFrame = 0,
                durationFrames = 120,
                beatIds = listOf("beat-1"),
                visualTreatment = CreatorVisualTreatment.KINETIC_TYPOGRAPHY,
                motionDescription = "A simple visual animates in."
            )
        )
    )
}
