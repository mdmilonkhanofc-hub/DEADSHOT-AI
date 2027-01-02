package com.deadshot.ai.core.workflow

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

enum class CreatorYouTubeJobState { DRAFT, APPROVED, UPLOAD_PENDING, UPLOADED_PRIVATE, VISIBILITY_CHANGE_APPROVED, VISIBILITY_CHANGE_PENDING, PUBLISHED, FAILED }

data class CreatorYouTubePublishJob(
    val id: String,
    val projectId: String,
    val videoPath: String,
    val videoSha256: String,
    val metadata: CreatorYouTubeMetadata,
    val metadataSha256: String,
    val visibility: CreatorYouTubeVisibility,
    val approval: CreatorYouTubePublishApproval? = null,
    val state: CreatorYouTubeJobState = CreatorYouTubeJobState.DRAFT,
    val youtubeVideoId: String? = null,
    val attempts: Int = 0,
    val lastError: String? = null,
    val updatedAtEpochMillis: Long = System.currentTimeMillis()
)

/** Encrypted local journal for approval-bound YouTube upload jobs; OAuth tokens are never stored. */
class CreatorYouTubePublishJobStore(root: File, private val protector: CreatorProjectDataProtector) {
    private val directory = File(root, "youtube-publish-jobs")
    init { if (!directory.exists() && !directory.mkdirs()) throw IOException("Cannot create YouTube job journal.") }

    @Synchronized fun saveDraft(job: CreatorYouTubePublishJob): CreatorYouTubePublishJob {
        validateId(job.id); validateId(job.projectId)
        require(job.videoPath.isNotBlank() && job.videoPath.length <= 2_048)
        require(job.videoSha256.matches(Regex("[a-fA-F0-9]{64}")))
        require(job.metadataSha256.equals(job.metadata.sha256(), true)) { "Metadata digest does not match snapshot." }
        require(job.metadata.validate().isEmpty()) { job.metadata.validate().joinToString(" ") }
        val existing = get(job.id)
        if (existing == null) {
            require(list().size < MAX_PUBLISH_JOBS) {
                "YouTube publish-job journal has reached its configured limit."
            }
        }
        if (existing != null && existing.state != CreatorYouTubeJobState.DRAFT) {
            throw IllegalStateException(
                "This job has already been approved, started or finished. Create a new job ID; do not reset an approval or a remote upload."
            )
        }
        require(job.visibility == CreatorYouTubeVisibility.PRIVATE) {
            "Every new upload draft must begin as PRIVATE."
        }
        val saved = job.copy(approval = null, state = CreatorYouTubeJobState.DRAFT,
            youtubeVideoId = null, attempts = 0, lastError = null, updatedAtEpochMillis = System.currentTimeMillis())
        write(saved); return saved
    }

    @Synchronized fun approve(id: String, receipt: CreatorYouTubePublishApproval): CreatorYouTubePublishJob {
        val job = get(id) ?: throw IOException("Publish job not found.")
        require(job.state == CreatorYouTubeJobState.DRAFT) {
            "Only a new draft can receive upload approval; failed or uncertain upload outcomes require reconciliation before another job is created."
        }
        require(job.visibility == CreatorYouTubeVisibility.PRIVATE) {
            "New video uploads must be staged as PRIVATE. Public visibility is a separate approval after upload."
        }
        require(job.metadata.validate().isEmpty())
        require(job.metadataSha256.equals(job.metadata.sha256(), true)) { "Metadata snapshot has changed." }
        require(receipt.matches(job.videoSha256, job.metadataSha256, CreatorYouTubeVisibility.PRIVATE)) {
            "Approval does not match exact content and visibility."
        }
        require(receipt.approvedAtEpochMillis in 1L..(System.currentTimeMillis() + 60_000L))
        require(receipt.expiresAtEpochMillis in (System.currentTimeMillis() + 1L)..(System.currentTimeMillis() + 15L * 60L * 1000L))
        return job.copy(approval = receipt, state = CreatorYouTubeJobState.APPROVED,
            updatedAtEpochMillis = System.currentTimeMillis()).also(::write)
    }

    @Synchronized fun beginUpload(id: String): CreatorYouTubePublishJob {
        val job = get(id) ?: throw IOException("Publish job not found.")
        require(job.state == CreatorYouTubeJobState.APPROVED)
        require(job.visibility == CreatorYouTubeVisibility.PRIVATE) {
            "The upload phase can only create a PRIVATE YouTube video."
        }
        require(job.metadataSha256.equals(job.metadata.sha256(), true)) { "Metadata snapshot has changed." }
        val receipt = job.approval ?: throw IllegalStateException("Owner approval required.")
        require(receipt.matches(job.videoSha256, job.metadataSha256, job.visibility)) { "Approval is stale." }
        return job.copy(state = CreatorYouTubeJobState.UPLOAD_PENDING, attempts = job.attempts + 1,
            lastError = null, updatedAtEpochMillis = System.currentTimeMillis()).also(::write)
    }

    @Synchronized fun markUploadedPrivate(id: String, videoId: String): CreatorYouTubePublishJob {
        val job = get(id) ?: throw IOException("Publish job not found.")
        require(job.state == CreatorYouTubeJobState.UPLOAD_PENDING && videoId.isNotBlank())
        return job.copy(state = CreatorYouTubeJobState.UPLOADED_PRIVATE, youtubeVideoId = videoId,
            visibility = CreatorYouTubeVisibility.PRIVATE, updatedAtEpochMillis = System.currentTimeMillis()).also(::write)
    }

    /**
     * Persists an ambiguous upload result without making the job retryable.
     * The remote API may have accepted the bytes even if the client lost its response.
     */
    @Synchronized fun recordUploadUncertain(id: String, reason: String): CreatorYouTubePublishJob {
        require(reason.isNotBlank())
        val job = get(id) ?: throw IOException("Publish job not found.")
        require(job.state == CreatorYouTubeJobState.UPLOAD_PENDING) {
            "Only an in-progress upload can record an uncertain outcome."
        }
        return job.copy(
            lastError = reason.take(1_000),
            updatedAtEpochMillis = System.currentTimeMillis()
        ).also(::write)
    }

    /** Public/unlisted transition requires a fresh approval bound to the exact uploaded media and metadata. */
    @Synchronized fun approveVisibilityChange(id: String, receipt: CreatorYouTubePublishApproval): CreatorYouTubePublishJob {
        val job = get(id) ?: throw IOException("Publish job not found.")
        require(job.state == CreatorYouTubeJobState.UPLOADED_PRIVATE)
        require(job.youtubeVideoId?.isNotBlank() == true) {
            "A YouTube video ID is required before changing visibility."
        }
        require(job.metadataSha256.equals(job.metadata.sha256(), true)) {
            "Metadata changed after the private upload; visibility approval must be refreshed."
        }
        require(receipt.visibility != CreatorYouTubeVisibility.PRIVATE)
        require(receipt.matches(job.videoSha256, job.metadataSha256, receipt.visibility))
        require(receipt.approvedAtEpochMillis in 1L..(System.currentTimeMillis() + 60_000L))
        require(receipt.expiresAtEpochMillis in (System.currentTimeMillis() + 1L)..(System.currentTimeMillis() + 15L * 60L * 1000L))
        return job.copy(visibility = receipt.visibility, approval = receipt, state = CreatorYouTubeJobState.VISIBILITY_CHANGE_APPROVED,
            updatedAtEpochMillis = System.currentTimeMillis()).also(::write)
    }

    @Synchronized fun beginVisibilityChange(id: String): CreatorYouTubePublishJob {
        val job = get(id) ?: throw IOException("Publish job not found.")
        require(job.state == CreatorYouTubeJobState.VISIBILITY_CHANGE_APPROVED)
        require(job.youtubeVideoId?.isNotBlank() == true)
        require(job.visibility != CreatorYouTubeVisibility.PRIVATE)
        require(job.metadataSha256.equals(job.metadata.sha256(), true)) {
            "Metadata changed after owner review; a new approval is required."
        }
        val receipt = job.approval ?: throw IllegalStateException("Fresh visibility approval required.")
        require(receipt.matches(job.videoSha256, job.metadataSha256, job.visibility)) {
            "Visibility approval is stale or bound to another video/metadata snapshot."
        }
        return job.copy(
            state = CreatorYouTubeJobState.VISIBILITY_CHANGE_PENDING,
            attempts = job.attempts + 1,
            lastError = null,
            updatedAtEpochMillis = System.currentTimeMillis()
        ).also(::write)
    }

    @Synchronized fun markPublished(id: String): CreatorYouTubePublishJob {
        val job = get(id) ?: throw IOException("Publish job not found.")
        require(job.state == CreatorYouTubeJobState.VISIBILITY_CHANGE_PENDING &&
            job.visibility != CreatorYouTubeVisibility.PRIVATE)
        require(job.lastError.isNullOrBlank()) {
            "Visibility outcome is uncertain; a fresh YouTube channel read must reconcile it before marking published."
        }
        val receipt = job.approval ?: throw IllegalStateException("Fresh visibility approval required.")
        require(receipt.matches(job.videoSha256, job.metadataSha256, job.visibility))
        return job.copy(state = CreatorYouTubeJobState.PUBLISHED,
            updatedAtEpochMillis = System.currentTimeMillis()).also(::write)
    }

    /**
     * A visibility response may be lost after YouTube has applied the requested change.
     * Retain VISIBILITY_CHANGE_PENDING until a fresh channel read reconciles the remote state.
     */
    @Synchronized fun recordVisibilityUncertain(id: String, reason: String): CreatorYouTubePublishJob {
        require(reason.isNotBlank())
        val job = get(id) ?: throw IOException("Publish job not found.")
        require(job.state == CreatorYouTubeJobState.VISIBILITY_CHANGE_PENDING)
        return job.copy(
            lastError = reason.take(1_000),
            updatedAtEpochMillis = System.currentTimeMillis()
        ).also(::write)
    }

        /**
     * Reconcile an uncertain visibility change only after the host has fetched the
     * current visibility for this exact video from YouTube's read API.
     */
    @Synchronized fun reconcileVisibilityOutcome(
        id: String,
        observedVisibility: CreatorYouTubeVisibility
    ): CreatorYouTubePublishJob {
        val job = get(id) ?: throw IOException("Publish job not found.")
        require(job.state == CreatorYouTubeJobState.VISIBILITY_CHANGE_PENDING && !job.lastError.isNullOrBlank()) {
            "Only an uncertain visibility outcome can be reconciled."
        }
        require(job.youtubeVideoId?.isNotBlank() == true) {
            "A verified YouTube video ID is required for reconciliation."
        }
        return when (observedVisibility) {
            job.visibility -> {
                val receipt = job.approval ?: throw IllegalStateException("The original owner approval is missing.")
                require(receipt.matches(job.videoSha256, job.metadataSha256, job.visibility)) {
                    "The original visibility approval no longer matches the exact media and metadata."
                }
                job.copy(
                    state = CreatorYouTubeJobState.PUBLISHED,
                    lastError = null,
                    updatedAtEpochMillis = System.currentTimeMillis()
                ).also(::write)
            }
            CreatorYouTubeVisibility.PRIVATE -> job.copy(
                state = CreatorYouTubeJobState.UPLOADED_PRIVATE,
                visibility = CreatorYouTubeVisibility.PRIVATE,
                approval = null,
                lastError = "YouTube read-back confirmed PRIVATE; a fresh visibility approval is required.",
                updatedAtEpochMillis = System.currentTimeMillis()
            ).also(::write)
            else -> throw IllegalStateException(
                "YouTube read-back returned a visibility different from both the approved target and PRIVATE; the job remains pending for manual reconciliation."
            )
        }
    }

    /** A failed visibility update leaves the uploaded video private and retryable only after fresh approval. */
    @Synchronized fun markVisibilityFailed(id: String, reason: String): CreatorYouTubePublishJob {
        require(reason.isNotBlank())
        val job = get(id) ?: throw IOException("Publish job not found.")
        require(job.state == CreatorYouTubeJobState.VISIBILITY_CHANGE_PENDING)
        return job.copy(
            state = CreatorYouTubeJobState.UPLOADED_PRIVATE,
            visibility = CreatorYouTubeVisibility.PRIVATE,
            approval = null,
            lastError = reason.take(1_000),
            updatedAtEpochMillis = System.currentTimeMillis()
        ).also(::write)
    }

    @Synchronized fun markFailed(id: String, reason: String): CreatorYouTubePublishJob {
        require(reason.isNotBlank())
        val job = get(id) ?: throw IOException("Publish job not found.")
        require(job.state == CreatorYouTubeJobState.UPLOAD_PENDING) {
            "Only an in-progress upload can be marked as upload-failed. A visibility failure must keep the existing video private."
        }
        return job.copy(state = CreatorYouTubeJobState.FAILED, approval = null, lastError = reason.take(1_000),
            updatedAtEpochMillis = System.currentTimeMillis()).also(::write)
    }

    @Synchronized fun get(id: String): CreatorYouTubePublishJob? {
        validateId(id)
        val file = File(directory, id + ".json")
        if (!file.exists()) return null
        if (!file.isFile || file.length() !in MIN_ENCRYPTED_JOB_BYTES.toLong()..MAX_ENCRYPTED_JOB_BYTES.toLong()) {
            throw IOException("Encrypted YouTube publish job has an invalid file type or size. Existing data was preserved.")
        }
        val encrypted = file.readBytes()
        val plaintext = try {
            protector.decrypt(encrypted)
        } catch (failure: Exception) {
            throw IOException("Encrypted YouTube publish job could not be authenticated or decrypted. Existing data was preserved.", failure)
        } finally {
            encrypted.fill(0)
        }
        return try {
            require(plaintext.size <= MAX_JOB_PLAINTEXT_BYTES) {
                "YouTube publish-job data exceeds the allowed size."
            }
            val json = JSONObject(String(plaintext, Charsets.UTF_8))
            val approvalJson = json.optJSONObject("approval")
            val result = CreatorYouTubePublishJob(
                id = json.getString("id"), projectId = json.getString("project"), videoPath = json.getString("path"),
                videoSha256 = json.getString("video_hash"), metadata = readMetadata(json.getJSONObject("metadata")),
                metadataSha256 = json.getString("metadata_hash"), visibility = CreatorYouTubeVisibility.valueOf(json.getString("visibility")),
                approval = approvalJson?.let { CreatorYouTubePublishApproval(it.getString("video"), it.getString("metadata"),
                    CreatorYouTubeVisibility.valueOf(it.getString("visibility")), it.getLong("at"), it.getBoolean("confirmed"),
                    it.optLong("expires", it.getLong("at") + 10L * 60L * 1000L)) },
                state = CreatorYouTubeJobState.valueOf(json.getString("state")),
                youtubeVideoId = if (json.isNull("youtube_id")) null else json.getString("youtube_id"),
                attempts = json.optInt("attempts"), lastError = if (json.isNull("error")) null else json.getString("error"),
                updatedAtEpochMillis = json.getLong("updated")
            )
            require(result.id == id) { "YouTube publish-job identity does not match its file name." }
            validateId(result.projectId)
            require(result.videoSha256.matches(Regex("[a-fA-F0-9]{64}"))) {
                "YouTube publish-job media digest is invalid."
            }
            require(result.metadataSha256.equals(result.metadata.sha256(), ignoreCase = true)) {
                "YouTube publish-job metadata digest is invalid."
            }
            require(result.videoPath.isNotBlank() && result.videoPath.length <= 2_048) {
                "YouTube publish-job path is invalid."
            }
            require(result.metadata.validate().isEmpty()) {
                "YouTube publish-job metadata failed validation."
            }
            result
        } catch (failure: Exception) {
            throw IOException("Encrypted YouTube publish job is corrupt or violates its integrity constraints. Existing data was preserved.", failure)
        } finally {
            plaintext.fill(0)
        }
    }

    @Synchronized fun list(): List<CreatorYouTubePublishJob> {
        val files = directory.listFiles()
            ?: throw IOException("Could not enumerate the YouTube publish-job journal safely.")
        val records = files.filter { it.isFile && it.extension == "json" }
        require(records.size <= MAX_PUBLISH_JOBS) {
            "YouTube publish-job journal exceeds the configured record limit."
        }
        return records.map { file ->
            get(file.nameWithoutExtension)
                ?: throw IOException("YouTube publish-job record disappeared during listing.")
        }.sortedByDescending { it.updatedAtEpochMillis }
    }

    private fun write(job: CreatorYouTubePublishJob) {
        val target = File(directory, job.id + ".json")
        val plaintext = encode(job).toString().toByteArray(Charsets.UTF_8)
        require(plaintext.size <= MAX_JOB_PLAINTEXT_BYTES) {
            "YouTube publish job exceeds the encrypted journal size limit."
        }
        val temp = File.createTempFile(".publish-", ".tmp", directory)
        try {
            val encrypted = protector.encrypt(plaintext)
            try {
                require(encrypted.size in MIN_ENCRYPTED_JOB_BYTES..MAX_ENCRYPTED_JOB_BYTES) {
                    "Encrypted YouTube publish job exceeds the journal size limit."
                }
                FileOutputStream(temp).use {
                    it.write(encrypted)
                    it.fd.sync()
                }
                try {
                    Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                    Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
            } finally {
                encrypted.fill(0)
            }
        } finally {
            plaintext.fill(0)
            if (temp.exists()) temp.delete()
        }
    }

    private fun encode(j: CreatorYouTubePublishJob) = JSONObject()
        .put("id", j.id).put("project", j.projectId).put("path", j.videoPath).put("video_hash", j.videoSha256)
        .put("metadata_hash", j.metadataSha256).put("visibility", j.visibility.name).put("state", j.state.name)
        .put("metadata", metadataJson(j.metadata))
        .put("approval", j.approval?.let { a -> JSONObject().put("video", a.videoSha256).put("metadata", a.metadataSha256)
            .put("visibility", a.visibility.name).put("at", a.approvedAtEpochMillis)
            .put("expires", a.expiresAtEpochMillis).put("confirmed", a.ownerConfirmed) } ?: JSONObject.NULL)
        .put("youtube_id", j.youtubeVideoId ?: JSONObject.NULL).put("attempts", j.attempts)
        .put("error", j.lastError ?: JSONObject.NULL).put("updated", j.updatedAtEpochMillis)

    private fun metadataJson(m: CreatorYouTubeMetadata) = JSONObject()
        .put("title", m.title).put("description", m.description).put("hashtags", JSONArray(m.hashtags))
        .put("tags", JSONArray(m.tags))
        .put("chapters", JSONArray().also { a -> m.chapters.forEach { a.put(JSONObject().put("seconds", it.startSeconds).put("label", it.label)) } })
        .put("points", JSONArray(m.keyPoints)).put("category", m.categoryId).put("language", m.language)
        .put("kids", m.madeForKids).put("thumbnail", m.thumbnailPath ?: JSONObject.NULL)

    private fun readMetadata(o: JSONObject): CreatorYouTubeMetadata {
        fun strings(key: String) = o.getJSONArray(key).let { a -> (0 until a.length()).map { a.getString(it) } }
        val chapters = o.getJSONArray("chapters")
        return CreatorYouTubeMetadata(o.getString("title"), o.getString("description"), strings("hashtags"), strings("tags"),
            (0 until chapters.length()).map { chapters.getJSONObject(it).let { c -> CreatorYouTubeChapter(c.getLong("seconds"), c.getString("label")) } },
            strings("points"), o.getString("category"), o.getString("language"), o.getBoolean("kids"),
            if (o.isNull("thumbnail")) null else o.getString("thumbnail"))
    }

    private fun validateId(id: String) { require(id.matches(Regex("[A-Za-z0-9._-]{4,64}"))) { "Invalid job/project ID." } }

    private companion object {
        const val MAX_PUBLISH_JOBS = 100
        const val MAX_JOB_PLAINTEXT_BYTES = 240_000
        const val MIN_ENCRYPTED_JOB_BYTES = 34
        const val MAX_ENCRYPTED_JOB_BYTES = 250_128
    }
}
