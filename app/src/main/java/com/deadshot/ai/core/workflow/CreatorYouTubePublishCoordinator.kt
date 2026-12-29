package com.deadshot.ai.core.workflow

import kotlinx.coroutines.CancellationException
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.security.MessageDigest

/**
 * Approval-bound YouTube delivery coordinator.
 * New media is always uploaded PRIVATE. A second owner approval is required
 * before a visibility change. Ambiguous upload failures are never auto-retried.
 */
class CreatorYouTubePublishCoordinator(
    private val privateProjectsRoot: File,
    private val jobs: CreatorYouTubePublishJobStore,
    private val youtube: CreatorYouTubeChannelManager
) {
    fun saveDraft(job: CreatorYouTubePublishJob): CreatorYouTubePublishJob {
        val video = resolveApprovedVideo(job.videoPath)
        require(video.isFile && video.canRead()) { "The selected final MP4 is missing or unreadable." }
        require(video.extension.equals("mp4", ignoreCase = true)) { "Only a final MP4 can enter the YouTube upload queue." }
        require(fileSha256(video).equals(job.videoSha256, ignoreCase = true)) {
            "The selected video does not match the reviewed SHA-256 digest."
        }
        return jobs.saveDraft(job)
    }

    /** Called only by a direct owner review/confirmation surface. */
    fun approvePrivateUpload(jobId: String, receipt: CreatorYouTubePublishApproval): CreatorYouTubePublishJob {
        val job = requireNotNull(jobs.get(jobId)) { "YouTube upload draft was not found." }
        require(job.visibility == CreatorYouTubeVisibility.PRIVATE) {
            "New uploads must remain PRIVATE until the separate visibility review."
        }
        val video = resolveApprovedVideo(job.videoPath)
        require(video.isFile && fileSha256(video).equals(job.videoSha256, ignoreCase = true)) {
            "The final MP4 changed after the draft was created. Review the new file and create a new draft."
        }
        require(job.metadataSha256.equals(job.metadata.sha256(), ignoreCase = true)) {
            "The metadata changed after draft creation. Review the new metadata."
        }
        return jobs.approve(jobId, receipt)
    }

    suspend fun uploadPrivate(jobId: String): CreatorYouTubePublishJob {
        val approved = requireNotNull(jobs.get(jobId)) { "YouTube upload job was not found." }
        require(approved.state == CreatorYouTubeJobState.APPROVED)
        require(approved.visibility == CreatorYouTubeVisibility.PRIVATE)
        val receipt = approved.approval ?: error("A fresh private-upload owner approval is required.")
        require(receipt.matches(
            approved.videoSha256,
            approved.metadataSha256,
            CreatorYouTubeVisibility.PRIVATE
        )) { "The owner approval is stale or does not match this exact video and metadata." }

        val video = resolveApprovedVideo(approved.videoPath)
        require(video.isFile && video.extension.equals("mp4", ignoreCase = true))
        require(fileSha256(video).equals(approved.videoSha256, ignoreCase = true)) {
            "The final video changed after owner approval. No upload was started."
        }
        require(approved.metadataSha256.equals(approved.metadata.sha256(), ignoreCase = true)) {
            "The metadata changed after owner approval. No upload was started."
        }

        val jobPending = jobs.beginUpload(jobId)
        val actionPayload = sha256(
            "upload:\${jobPending.videoSha256}:\${jobPending.metadata.sha256()}:\${CreatorYouTubeVisibility.PRIVATE}"
        )
        val actionApproval = CreatorYouTubeChannelActionApproval(
            action = CreatorYouTubeActionKind.UPLOAD,
            resourceId = jobPending.videoSha256,
            payloadSha256 = actionPayload,
            approvedAtEpochMillis = receipt.approvedAtEpochMillis,
            expiresAtEpochMillis = receipt.expiresAtEpochMillis,
            ownerConfirmed = receipt.ownerConfirmed
        )

        try {
            val result = youtube.uploadVideo(
                file = video,
                metadata = jobPending.metadata,
                visibility = CreatorYouTubeVisibility.PRIVATE,
                approval = actionApproval
            )
            return jobs.markUploadedPrivate(jobId, result.videoId)
        } catch (cancelled: CancellationException) {
            // The upload may have reached YouTube. Leave UPLOAD_PENDING for explicit reconciliation.
            throw cancelled
        } catch (failure: Exception) {
            jobs.recordUploadUncertain(
                jobId,
                failure.message ?: failure.javaClass.simpleName
            )
            throw IOException(
                "YouTube upload outcome is uncertain. The job remains UPLOAD_PENDING and will not be retried automatically. Reconcile the channel before creating another upload.",
                failure
            )
        }
    }

    /** Called only after a separate owner review of the already-uploaded PRIVATE video. */
    fun approveVisibilityChange(
        jobId: String,
        receipt: CreatorYouTubePublishApproval
    ): CreatorYouTubePublishJob = jobs.approveVisibilityChange(jobId, receipt)

    suspend fun applyApprovedVisibilityChange(jobId: String): CreatorYouTubePublishJob {
        val job = requireNotNull(jobs.get(jobId)) { "YouTube upload job was not found." }
        require(job.state == CreatorYouTubeJobState.VISIBILITY_CHANGE_APPROVED)
        val videoId = job.youtubeVideoId?.takeIf(String::isNotBlank)
            ?: throw IllegalStateException("The private YouTube video ID is missing.")
        require(job.visibility != CreatorYouTubeVisibility.PRIVATE)
        val receipt = job.approval ?: error("A fresh visibility-change owner approval is required.")
        require(receipt.matches(job.videoSha256, job.metadataSha256, job.visibility)) {
            "The visibility approval is stale or bound to another video/metadata snapshot."
        }
        require(job.metadataSha256.equals(job.metadata.sha256(), ignoreCase = true)) {
            "The metadata changed after approval; review and approve again."
        }

        val jobPending = jobs.beginVisibilityChange(jobId)
        val actionApproval = CreatorYouTubeChannelActionApproval(
            action = CreatorYouTubeActionKind.CHANGE_VISIBILITY,
            resourceId = videoId,
            payloadSha256 = sha256("visibility:\${jobPending.visibility}"),
            approvedAtEpochMillis = receipt.approvedAtEpochMillis,
            expiresAtEpochMillis = receipt.expiresAtEpochMillis,
            ownerConfirmed = receipt.ownerConfirmed
        )
        try {
            youtube.changeVideoVisibility(videoId, jobPending.visibility, actionApproval)
            return jobs.markPublished(jobId)
        } catch (cancelled: CancellationException) {
            // The remote visibility change may have succeeded. Keep the pending state for reconciliation.
            throw cancelled
        } catch (failure: Exception) {
            jobs.markVisibilityFailed(
                jobId,
                failure.message ?: failure.javaClass.simpleName
            )
            throw failure
        }
    }

    fun pendingReconciliation(): List<CreatorYouTubePublishJob> =
        jobs.list().filter {
            it.state == CreatorYouTubeJobState.UPLOAD_PENDING ||
                it.state == CreatorYouTubeJobState.VISIBILITY_CHANGE_PENDING
        }

    private fun resolveApprovedVideo(path: String): File {
        val root = privateProjectsRoot.canonicalFile
        val file = File(path).canonicalFile
        val prefix = root.canonicalPath + File.separator
        require(file.canonicalPath.startsWith(prefix)) {
            "YouTube delivery files must remain inside DEADSHOT's private Creator project storage."
        }
        return file
    }

    private fun fileSha256(file: File): String = FileInputStream(file).use { input ->
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(256 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
