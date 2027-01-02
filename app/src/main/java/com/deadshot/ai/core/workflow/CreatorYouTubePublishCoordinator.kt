package com.deadshot.ai.core.workflow

import android.content.ContentResolver
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID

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
    /** Imports a selected MP4 into app-private storage and creates a PRIVATE upload draft. */
    suspend fun importPrivateDraft(
        resolver: ContentResolver,
        uri: Uri
    ): CreatorYouTubePublishJob = withContext(Dispatchers.IO) {
        val displayName = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (column >= 0) cursor.getString(column) else null
                } else null
            }.orEmpty().ifBlank { "video.mp4" }
        require(displayName.endsWith(".mp4", ignoreCase = true)) {
            "Choose a final MP4 video file."
        }
        val mimeType = resolver.getType(uri)
        require(mimeType == null || mimeType.equals("video/mp4", ignoreCase = true)) {
            "The selected file is not reported as video/mp4."
        }

        val directory = File(privateProjectsRoot, "youtube-staging").canonicalFile
        if (!directory.exists() && !directory.mkdirs()) throw IOException("Could not create private YouTube staging storage.")
        val freeBytes = StatFs(directory.absolutePath).availableBytes
        val usableBytes = (freeBytes - MINIMUM_REMAINING_FREE_BYTES).coerceAtLeast(0L)
        require(usableBytes >= MINIMUM_USABLE_VIDEO_BYTES) {
            "Not enough free phone storage. Keep at least 512 MiB free after importing the video."
        }
        val temporary = File.createTempFile(".youtube-import-", ".part", directory)
        val destination = File(directory, UUID.randomUUID().toString().replace("-", "") + ".mp4")
        val digest = MessageDigest.getInstance("SHA-256")
        var copied = 0L
        try {
            val input = resolver.openInputStream(uri)
                ?: throw IOException("Android could not open the selected MP4.")
            input.use { source ->
                FileOutputStream(temporary).use { target ->
                    val buffer = ByteArray(COPY_BUFFER_BYTES)
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        copied += count
                        require(copied <= MAX_VIDEO_BYTES && copied <= usableBytes) {
                            "The MP4 exceeds the available private staging storage limit."
                        }
                        digest.update(buffer, 0, count)
                        target.write(buffer, 0, count)
                    }
                    target.flush()
                    target.fd.sync()
                }
            }
            require(copied >= MINIMUM_VIDEO_BYTES) { "The selected MP4 is empty or too small." }
            val header = ByteArray(12)
            FileInputStream(temporary).use { input ->
                require(input.read(header) == header.size &&
                    String(header, 4, 4, Charsets.US_ASCII) == "ftyp"
                ) { "The selected file does not have an MP4 ftyp container header." }
            }
            if (!temporary.renameTo(destination)) throw IOException("Could not commit the private MP4 import.")
            val title = displayName.removeSuffix(".mp4").removeSuffix(".MP4")
                .replace(Regex("\\s+"), " ").trim().take(100).ifBlank { "Untitled video" }
            val metadata = CreatorYouTubeMetadata(
                title = title,
                description = "Private upload draft. Review the video, title, description, audience and visibility before approving any YouTube action.",
                hashtags = emptyList(),
                tags = emptyList(),
                chapters = emptyList(),
                keyPoints = listOf("Content and claims require owner review before publication."),
                categoryId = "27",
                language = "bn",
                madeForKids = false,
                thumbnailPath = null
            )
            val job = CreatorYouTubePublishJob(
                id = destination.nameWithoutExtension,
                projectId = "youtube-staging",
                videoPath = destination.canonicalPath,
                videoSha256 = digest.digest().joinToString("") { "%02x".format(it) },
                metadata = metadata,
                metadataSha256 = metadata.sha256(),
                visibility = CreatorYouTubeVisibility.PRIVATE
            )
            saveDraftOnIo(job)
        } catch (error: Throwable) {
            temporary.delete()
            destination.delete()
            throw error
        } finally {
            if (temporary.exists()) temporary.delete()
        }
    }

    fun getJob(jobId: String): CreatorYouTubePublishJob? = jobs.get(jobId)
    fun listJobs(): List<CreatorYouTubePublishJob> = jobs.list()

    /** This method is called only by the explicit owner-review button in Settings. */
    suspend fun confirmPrivateUpload(jobId: String): CreatorYouTubePublishJob = withContext(Dispatchers.IO) {
        val job = requireNotNull(jobs.get(jobId)) { "YouTube upload draft was not found." }
        val now = System.currentTimeMillis()
        val receipt = CreatorYouTubePublishApproval(
            videoSha256 = job.videoSha256,
            metadataSha256 = job.metadataSha256,
            visibility = CreatorYouTubeVisibility.PRIVATE,
            approvedAtEpochMillis = now,
            ownerConfirmed = true,
            expiresAtEpochMillis = now + OWNER_APPROVAL_TTL_MS
        )
        approvePrivateUploadOnIo(jobId, receipt)
    }

    /** Separate explicit owner review for PUBLIC or UNLISTED visibility. */
    fun confirmVisibilityChange(
        jobId: String,
        visibility: CreatorYouTubeVisibility
    ): CreatorYouTubePublishJob {
        require(visibility != CreatorYouTubeVisibility.PRIVATE)
        val job = requireNotNull(jobs.get(jobId)) { "YouTube upload job was not found." }
        require(job.state == CreatorYouTubeJobState.UPLOADED_PRIVATE)
        val now = System.currentTimeMillis()
        return approveVisibilityChange(
            jobId,
            CreatorYouTubePublishApproval(
                videoSha256 = job.videoSha256,
                metadataSha256 = job.metadataSha256,
                visibility = visibility,
                approvedAtEpochMillis = now,
                ownerConfirmed = true,
                expiresAtEpochMillis = now + OWNER_APPROVAL_TTL_MS
            )
        )
    }

    suspend fun saveDraft(job: CreatorYouTubePublishJob): CreatorYouTubePublishJob = withContext(Dispatchers.IO) {
        saveDraftOnIo(job)
    }

    private fun saveDraftOnIo(job: CreatorYouTubePublishJob): CreatorYouTubePublishJob {
        val video = resolveApprovedVideo(job.videoPath)
        require(video.isFile && video.canRead()) { "The selected final MP4 is missing or unreadable." }
        require(video.extension.equals("mp4", ignoreCase = true)) { "Only a final MP4 can enter the YouTube upload queue." }
        require(fileSha256(video).equals(job.videoSha256, ignoreCase = true)) {
            "The selected video does not match the reviewed SHA-256 digest."
        }
        return jobs.saveDraft(job)
    }

    /** Called only by a direct owner review/confirmation surface. */
    suspend fun approvePrivateUpload(jobId: String, receipt: CreatorYouTubePublishApproval): CreatorYouTubePublishJob = withContext(Dispatchers.IO) {
        approvePrivateUploadOnIo(jobId, receipt)
    }

    private fun approvePrivateUploadOnIo(jobId: String, receipt: CreatorYouTubePublishApproval): CreatorYouTubePublishJob {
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
        val capabilities = youtube.grantedCapabilities()
        require(CreatorYouTubeCapability.UPLOAD_VIDEO in capabilities) {
            "Grant the separate YouTube upload scope before starting a private upload."
        }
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
        require(withContext(Dispatchers.IO) { fileSha256(video) }.equals(approved.videoSha256, ignoreCase = true)) {
            "The final video changed after owner approval. No upload was started."
        }
        require(approved.metadataSha256.equals(approved.metadata.sha256(), ignoreCase = true)) {
            "The metadata changed after owner approval. No upload was started."
        }

        val jobPending = jobs.beginUpload(jobId)
        val actionPayload = sha256(
            "upload:${jobPending.videoSha256}:${jobPending.metadata.sha256()}:${CreatorYouTubeVisibility.PRIVATE}"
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
        val capabilities = youtube.grantedCapabilities()
        require(CreatorYouTubeCapability.CHANGE_VISIBILITY in capabilities) {
            "Grant the separate YouTube channel-management scope before changing visibility."
        }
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
            payloadSha256 = sha256("visibility:${jobPending.visibility}"),
            approvedAtEpochMillis = receipt.approvedAtEpochMillis,
            expiresAtEpochMillis = receipt.expiresAtEpochMillis,
            ownerConfirmed = receipt.ownerConfirmed
        )
        try {
            youtube.changeVideoVisibility(videoId, jobPending.visibility, actionApproval)
        } catch (cancelled: CancellationException) {
            // The remote visibility change may have succeeded. Keep the pending state for reconciliation.
            throw cancelled
        } catch (failure: Exception) {
            jobs.recordVisibilityUncertain(
                jobId,
                failure.message ?: failure.javaClass.simpleName
            )
            throw IOException(
                "YouTube visibility outcome is uncertain. The job remains pending and will not be retried automatically. Read the channel state before any further change.",
                failure
            )
        }
        // If local persistence fails after YouTube confirmed success, keep the job
        // pending; never rewrite the local journal to claim the remote state is still private.
        return jobs.markPublished(jobId)
    }

    fun pendingReconciliation(): List<CreatorYouTubePublishJob> =
        jobs.list().filter {
            it.state == CreatorYouTubeJobState.UPLOAD_PENDING ||
                it.state == CreatorYouTubeJobState.VISIBILITY_CHANGE_PENDING
        }

    /**
     * Read the exact uploaded video back from YouTube before resolving an uncertain
     * visibility mutation. No retry or state change is made when the read is unavailable.
     */
    suspend fun reconcileVisibility(jobId: String): CreatorYouTubePublishJob {
        val job = jobs.get(jobId) ?: throw IOException("Publish job not found.")
        require(job.state == CreatorYouTubeJobState.VISIBILITY_CHANGE_PENDING && !job.lastError.isNullOrBlank()) {
            "This job has no uncertain visibility outcome to reconcile."
        }
        val videoId = job.youtubeVideoId ?: throw IOException("Uncertain YouTube job has no video ID.")
        require(CreatorYouTubeCapability.READ_VIDEOS in youtube.grantedCapabilities()) {
            "Read-videos OAuth permission is required to reconcile the remote visibility."
        }
        var pageToken: String? = null
        repeat(20) {
            val page = youtube.listVideos(pageToken = pageToken, pageSize = 100)
            val remote = page.items.firstOrNull { it.videoId == videoId }
            if (remote != null) {
                return jobs.reconcileVisibilityOutcome(jobId, remote.visibility)
            }
            pageToken = page.nextPageToken
            if (pageToken.isNullOrBlank()) {
                throw IOException("YouTube read-back did not return the uncertain video; the job remains pending.")
            }
        }
        throw IOException("YouTube read-back exceeded the bounded reconciliation page limit; the job remains pending.")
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

    private companion object {
        const val COPY_BUFFER_BYTES = 256 * 1024
        const val MINIMUM_VIDEO_BYTES = 16L * 1024L
        const val MINIMUM_USABLE_VIDEO_BYTES = 16L * 1024L
        const val MAX_VIDEO_BYTES = 1_500L * 1024L * 1024L
        const val MINIMUM_REMAINING_FREE_BYTES = 512L * 1024L * 1024L
        const val OWNER_APPROVAL_TTL_MS = 5L * 60L * 1000L
    }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
