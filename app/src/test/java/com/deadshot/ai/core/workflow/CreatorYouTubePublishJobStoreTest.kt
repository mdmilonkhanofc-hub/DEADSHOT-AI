package com.deadshot.ai.core.workflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class CreatorYouTubePublishJobStoreTest {
    private class TestProtector : CreatorProjectDataProtector {
        override fun encrypt(plaintext: ByteArray): ByteArray = plaintext.copyOf()
        override fun decrypt(ciphertext: ByteArray): ByteArray = ciphertext.copyOf()
    }

    private fun metadata() = CreatorYouTubeMetadata(
        title = "DEADSHOT test upload",
        description = "Reviewed private staging upload.",
        hashtags = listOf("#Science"),
        tags = listOf("science", "education"),
        chapters = emptyList(),
        keyPoints = listOf("Owner reviewed draft."),
        categoryId = "27",
        language = "en",
        madeForKids = false,
        thumbnailPath = null
    )

    private fun newJob(visibility: CreatorYouTubeVisibility = CreatorYouTubeVisibility.PRIVATE): CreatorYouTubePublishJob {
        val metadata = metadata()
        return CreatorYouTubePublishJob(
            id = "job_test_001",
            projectId = "project_test_001",
            videoPath = "/private/creator/final.mp4",
            videoSha256 = "a".repeat(64),
            metadata = metadata,
            metadataSha256 = metadata.sha256(),
            visibility = visibility
        )
    }

    private fun approval(job: CreatorYouTubePublishJob, visibility: CreatorYouTubeVisibility): CreatorYouTubePublishApproval {
        val now = System.currentTimeMillis()
        return CreatorYouTubePublishApproval(
            videoSha256 = job.videoSha256,
            metadataSha256 = job.metadataSha256,
            visibility = visibility,
            approvedAtEpochMillis = now,
            ownerConfirmed = true,
            expiresAtEpochMillis = now + 5 * 60_000L
        )
    }

    private fun store(): CreatorYouTubePublishJobStore {
        val root = Files.createTempDirectory("youtube-publish-test").toFile()
        root.deleteOnExit()
        return CreatorYouTubePublishJobStore(root, TestProtector())
    }

    @Test
    fun uploadMustBeApprovedForPrivateStagingOnly() {
        val store = store()
        val draft = store.saveDraft(newJob(CreatorYouTubeVisibility.PRIVATE))
        assertEquals(CreatorYouTubeJobState.DRAFT, draft.state)
        val approved = store.approve(draft.id, approval(draft, CreatorYouTubeVisibility.PRIVATE))
        assertEquals(CreatorYouTubeJobState.APPROVED, approved.state)
        assertEquals(CreatorYouTubeJobState.UPLOAD_PENDING, store.beginUpload(draft.id).state)
        assertEquals(
            CreatorYouTubeJobState.UPLOADED_PRIVATE,
            store.markUploadedPrivate(draft.id, "youtube-video-123").state
        )
        assertEquals(CreatorYouTubeVisibility.PRIVATE, store.get(draft.id)?.visibility)
    }

    @Test
    fun publicUploadApprovalIsRejectedBeforePrivateStaging() {
        val store = store()
        val failure = runCatching {
            store.saveDraft(newJob(CreatorYouTubeVisibility.PUBLIC))
        }
        assertTrue(failure.isFailure)
    }

    @Test
    fun visibilityChangeHasItsOwnApprovalAndExecutionStates() {
        val store = store()
        val draft = store.saveDraft(newJob())
        store.approve(draft.id, approval(draft, CreatorYouTubeVisibility.PRIVATE))
        store.beginUpload(draft.id)
        store.markUploadedPrivate(draft.id, "youtube-video-456")

        val visibilityApproved = store.approveVisibilityChange(
            draft.id,
            approval(draft, CreatorYouTubeVisibility.PUBLIC)
        )
        assertEquals(CreatorYouTubeJobState.VISIBILITY_CHANGE_APPROVED, visibilityApproved.state)

        assertTrue(runCatching { store.markPublished(draft.id) }.isFailure)
        assertEquals(
            CreatorYouTubeJobState.VISIBILITY_CHANGE_PENDING,
            store.beginVisibilityChange(draft.id).state
        )
        assertEquals(CreatorYouTubeJobState.PUBLISHED, store.markPublished(draft.id).state)
    }

    @Test
    fun failedVisibilityUpdateKeepsVideoPrivateAndRequiresFreshApproval() {
        val store = store()
        val draft = store.saveDraft(newJob())
        store.approve(draft.id, approval(draft, CreatorYouTubeVisibility.PRIVATE))
        store.beginUpload(draft.id)
        store.markUploadedPrivate(draft.id, "youtube-video-789")
        store.approveVisibilityChange(draft.id, approval(draft, CreatorYouTubeVisibility.PUBLIC))
        store.beginVisibilityChange(draft.id)

        val recovered = store.markVisibilityFailed(draft.id, "YouTube API timeout.")
        assertEquals(CreatorYouTubeJobState.UPLOADED_PRIVATE, recovered.state)
        assertEquals(CreatorYouTubeVisibility.PRIVATE, recovered.visibility)
        assertNull(recovered.approval)
        assertNull(store.get(draft.id)?.approval)
    }

    @Test
    fun uncertainVisibilityOutcomeCannotBeRetriedOrMarkedPublishedAutomatically() {
        val store = store()
        val draft = store.saveDraft(newJob())
        store.approve(draft.id, approval(draft, CreatorYouTubeVisibility.PRIVATE))
        store.beginUpload(draft.id)
        store.markUploadedPrivate(draft.id, "youtube-video-uncertain")
        store.approveVisibilityChange(draft.id, approval(draft, CreatorYouTubeVisibility.PUBLIC))
        store.beginVisibilityChange(draft.id)

        val uncertain = store.recordVisibilityUncertain(draft.id, "Lost response after PUT.")
        assertEquals(CreatorYouTubeJobState.VISIBILITY_CHANGE_PENDING, uncertain.state)
        assertTrue(runCatching { store.beginVisibilityChange(draft.id) }.isFailure)
        assertTrue(runCatching { store.markPublished(draft.id) }.isFailure)
    }

    @Test
    fun uncertainUploadOutcomeCannotBeReapprovedOrRetried() {
        val store = store()
        val draft = store.saveDraft(newJob())
        store.approve(draft.id, approval(draft, CreatorYouTubeVisibility.PRIVATE))
        store.beginUpload(draft.id)
        store.recordUploadUncertain(draft.id, "Upload request timed out.")
        val pending = requireNotNull(store.get(draft.id))
        assertEquals(CreatorYouTubeJobState.UPLOAD_PENDING, pending.state)
        assertTrue(runCatching { store.beginUpload(draft.id) }.isFailure)
        assertTrue(runCatching { store.approve(draft.id, approval(draft, CreatorYouTubeVisibility.PRIVATE)) }.isFailure)
    }

    @Test
    fun anUploadedJobCannotBeResetIntoAnotherUploadDraft() {
        val store = store()
        val draft = store.saveDraft(newJob())
        store.approve(draft.id, approval(draft, CreatorYouTubeVisibility.PRIVATE))
        store.beginUpload(draft.id)
        store.markUploadedPrivate(draft.id, "youtube-video-999")
        assertTrue(runCatching { store.beginUpload(draft.id) }.isFailure)
        assertTrue(runCatching { store.saveDraft(draft) }.isFailure)
    }
}
