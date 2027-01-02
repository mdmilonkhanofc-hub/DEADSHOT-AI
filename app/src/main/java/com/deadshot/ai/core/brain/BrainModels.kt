package com.deadshot.ai.core.brain

import com.deadshot.ai.core.domain.ActionKind
import com.deadshot.ai.core.domain.ActionRisk
import java.security.MessageDigest
import java.util.UUID

enum class TaskStatus { QUEUED, NEEDS_APPROVAL, RUNNING, SUCCEEDED, SUCCEEDED_UNVERIFIED, FAILED, BLOCKED }

data class BrainTask(
    val id: String,
    val instruction: String,
    val skillId: String,
    val actionKind: ActionKind = ActionKind.UNKNOWN,
    val requiresApproval: Boolean = false,
    val sensitivity: DataSensitivity = DataSensitivity.PERSONAL,
    /** Set only by the host after the owner approves the exact task payload. */
    val ownerApproved: Boolean = false,
    /** One execution attempt; prevents receipts from an earlier identical task being replayed. */
    val executionNonce: String = UUID.randomUUID().toString(),
    /** Host-resolved Dynamic Skill affinity; never supplied by model output. */
    val group: BrainGroup? = null,
    /** Canonical Personal Agent identity resolved by the host, never by model output. */
    val agentId: String? = null,
    /** Exact host-approved permission IDs available to this agent task. */
    val permissionIds: Set<String> = emptySet(),
    /** Explicit approval to transfer non-public task data to the selected external tool. */
    val ownerApprovedDataTransfer: Boolean = false
) {
    init {
        require(agentId == null || agentId.matches(Regex("[a-z][a-z0-9._-]{1,63}"))) {
            "Brain task agent identity is invalid."
        }
        require(permissionIds.size <= 32 &&
            permissionIds.all { it.matches(Regex("[a-z][a-z0-9._-]{1,80}")) }
        ) { "Brain task permission scope is invalid." }
        require(agentId != null || permissionIds.isEmpty()) {
            "Agent permission IDs cannot exist without a host-resolved agent identity."
        }
    }
}

/**
 * Host-side evidence that a concrete skill verifier re-opened its artifact and checked
 * the exact task/output. Hashes bind this receipt to one immutable execution payload.
 * A model's self-assessment or a plain Result.success() is never a verification receipt.
 */
data class SkillVerificationReceipt(
    val taskId: String,
    val skillId: String,
    val sensitivity: DataSensitivity,
    val executionNonce: String,
    val verifierId: String,
    val verifierVersion: String,
    val artifactId: String,
    val artifactSha256: String,
    val evidenceReference: String,
    val inputSha256: String,
    val outputSha256: String,
    val verifiedAtEpochMillis: Long
) {
    fun matches(task: BrainTask, output: String, nowEpochMillis: Long = System.currentTimeMillis()): Boolean =
        matchesStoredExecution(
            taskId = task.id,
            skillId = task.skillId,
            executionNonce = task.executionNonce,
            sensitivity = task.sensitivity,
            inputSha256 = taskInputSha256(task),
            output = output,
            nowEpochMillis = nowEpochMillis
        )

    fun matchesStoredExecution(
        taskId: String,
        skillId: String,
        executionNonce: String,
        sensitivity: DataSensitivity,
        inputSha256: String,
        output: String,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): Boolean =
        this.taskId == taskId &&
            this.skillId == skillId &&
            this.executionNonce == executionNonce &&
            this.sensitivity == sensitivity &&
            verifierId.isNotBlank() &&
            verifierVersion.isNotBlank() &&
            artifactId.isNotBlank() &&
            evidenceReference.isNotBlank() &&
            SHA256.matches(artifactSha256) &&
            this.inputSha256 == inputSha256 &&
            outputSha256 == sha256(output) &&
            verifiedAtEpochMillis >= nowEpochMillis - MAX_RECEIPT_AGE_MILLIS &&
            verifiedAtEpochMillis <= nowEpochMillis + MAX_FUTURE_SKEW_MILLIS

    companion object {
        private val SHA256 = Regex("^[a-fA-F0-9]{64}$")
        private const val MAX_FUTURE_SKEW_MILLIS = 30_000L
        private const val MAX_RECEIPT_AGE_MILLIS = 5L * 60L * 1_000L

        fun create(
            task: BrainTask,
            output: String,
            verifierId: String,
            verifierVersion: String,
            artifactId: String,
            artifactSha256: String,
            evidenceReference: String,
            verifiedAtEpochMillis: Long = System.currentTimeMillis()
        ) = SkillVerificationReceipt(
            taskId = task.id,
            skillId = task.skillId,
            sensitivity = task.sensitivity,
            executionNonce = task.executionNonce,
            verifierId = verifierId,
            verifierVersion = verifierVersion,
            artifactId = artifactId,
            artifactSha256 = artifactSha256,
            evidenceReference = evidenceReference,
            inputSha256 = taskInputSha256(task),
            outputSha256 = sha256(output),
            verifiedAtEpochMillis = verifiedAtEpochMillis
        )

        fun inputSha256(task: BrainTask): String = taskInputSha256(task)

        private fun taskInputSha256(task: BrainTask): String {
            val canonicalInput = listOf(
                task.id,
                task.skillId,
                task.actionKind.name,
                task.sensitivity.name,
                task.ownerApproved.toString(),
                task.executionNonce,
                task.group?.id.orEmpty(),
                task.agentId.orEmpty(),
                task.ownerApprovedDataTransfer.toString(),
                task.permissionIds.sorted().joinToString(","),
                task.instruction
            ).joinToString("") { field -> "${field.length}:$field" }
            return sha256(canonicalInput)
        }

        private fun sha256(value: String): String =
            MessageDigest.getInstance("SHA-256")
                .digest(value.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
    }
}

data class BrainTaskResult(
    val taskId: String,
    val status: TaskStatus,
    /** User-facing execution/verification state; never overloaded as raw dependency output. */
    val message: String,
    /** Exact adapter output, passed downstream only as untrusted task data. */
    val output: String? = null,
    val verificationReceipt: SkillVerificationReceipt? = null,
    /** Effective scope used by the host after manifest and dependency policy inheritance. */
    val sensitivity: DataSensitivity = DataSensitivity.CONFIDENTIAL,
    val executionNonce: String? = null,
    val inputSha256: String? = null
)

enum class DataSensitivity { PUBLIC, PERSONAL, CONFIDENTIAL }

/** Owner-provided JPEG image data held in memory for one provider request. */
data class ModelImage(val mimeType: String, val bytes: ByteArray) {
    init {
        require(mimeType == "image/jpeg") { "Only compressed JPEG images are supported." }
        require(bytes.isNotEmpty()) { "Image payload is empty." }
        val runtime = Runtime.getRuntime()
        val usedBytes = runtime.totalMemory() - runtime.freeMemory()
        val heapHeadroom = (runtime.maxMemory() - usedBytes).coerceAtLeast(0L)
        // Base64/JSON serialization temporarily duplicates image bytes. This is a
        // runtime-derived memory-safety budget, not a fixed image/file-size ceiling.
        val safeBufferedBytes = heapHeadroom / IMAGE_SERIALIZATION_RESERVE_DIVISOR
        require(bytes.size.toLong() <= safeBufferedBytes) {
            "Image exceeds the current Android memory budget. The provider/model may also enforce its own image limits."
        }
    }

    companion object {
        private const val IMAGE_SERIALIZATION_RESERVE_DIVISOR = 4L
    }
}

/**
 * One owner-selected inline media attachment. Bytes must originate from the app-private
 * attachment store; MIME families are explicit and unknown types never reach providers.
 */
data class ModelMedia(
    val mimeType: String,
    val bytes: ByteArray,
    /** Non-null only when media remains file-backed and must be uploaded by the provider adapter. */
    val sourceFile: java.io.File? = null,
    val sourceSizeBytes: Long = bytes.size.toLong(),
    val sourceSha256: String? = null,
    val displayName: String = "attachment"
) {
    val interactionType: String
        get() = when {
            mimeType.startsWith("image/") -> "image"
            mimeType.startsWith("audio/") -> "audio"
            mimeType.startsWith("video/") -> "video"
            else -> "document"
        }

    val sizeBytes: Long
        get() = sourceFile?.let { sourceSizeBytes } ?: bytes.size.toLong()

    val isFileBacked: Boolean get() = sourceFile != null

    init {
        require(mimeType in SUPPORTED_MIME_TYPES) {
            "The selected media type is not supported by the configured multimodal provider."
        }
        if (sourceFile == null) {
            require(bytes.isNotEmpty()) { "Media attachment is empty." }
            require(sourceSizeBytes == bytes.size.toLong()) {
                "Inline media size does not match its in-memory payload."
            }
        } else {
            require(bytes.isEmpty()) { "File-backed media must not also retain a full in-memory copy." }
            require(sourceSizeBytes > 0L) { "Media attachment is empty." }
            require(sourceFile.isFile && sourceFile.canRead() && sourceFile.length() == sourceSizeBytes) {
                "File-backed media source is missing or its size does not match the verified metadata."
            }
            require(sourceSha256?.matches(SHA256_PATTERN) == true) {
                "File-backed media requires a verified SHA-256 digest."
            }
            require(
                displayName.isNotBlank() &&
                    displayName.length <= 180 &&
                    displayName.none { it.code < 32 || it.code == 127 }
            ) {
                "File-backed media display name is invalid."
            }
        }
    }

    companion object {
        private val SHA256_PATTERN = Regex("^[a-fA-F0-9]{64}$")

        fun fromPrivateFile(
            mimeType: String,
            file: java.io.File,
            sizeBytes: Long,
            sha256: String,
            displayName: String
        ): ModelMedia = ModelMedia(
            mimeType = mimeType,
            bytes = byteArrayOf(),
            sourceFile = file,
            sourceSizeBytes = sizeBytes,
            sourceSha256 = sha256.lowercase(),
            displayName = displayName
        )

        val SUPPORTED_MIME_TYPES = setOf(
            "image/jpeg", "image/png", "image/webp", "image/heic", "image/heif",
            "audio/wav", "audio/mp3", "audio/aiff", "audio/aac", "audio/ogg", "audio/flac",
            "video/mp4", "video/mpeg", "video/mov", "video/avi", "video/x-flv",
            "video/mpg", "video/webm", "video/wmv", "video/3gpp",
            "application/pdf"
        )
    }
}

enum class ProviderPurpose { PRIMARY, INDEPENDENT_REVIEW }

enum class ProviderMode { AUTO, LOCAL_ONLY, CLOUD_ONLY }

/** Family labels stop the current request from retrying through sibling API keys/projects after quota failure. */
enum class ProviderFamily { GEMINI, GROQ, LOCAL, OTHER }

data class ModelRequest(
    val prompt: String,
    val sensitivity: DataSensitivity = DataSensitivity.PERSONAL,
    val image: ModelImage? = null,
    /** Explicit provider boundary for owner-approved local-only or cloud-only operations. */
    val providerMode: ProviderMode = ProviderMode.AUTO,
    /** Skill manifests may set this explicitly; free-form chat uses the bilingual classifier. */
    val group: BrainGroup? = null,
    /** Explicit lane for primary generation or a dedicated independent-review provider. */
    val purpose: ProviderPurpose = ProviderPurpose.PRIMARY,
    /** Optional host-approved cloud provider host allowlist; empty leaves general chat routing unchanged. */
    val allowedProviderOrigins: Set<String> = emptySet(),
    /** App-private, memory-budgeted multimodal input; providers must opt in per MIME type. */
    val media: List<ModelMedia> = emptyList(),
    /** Stable per-logical-request identifier propagated through provider failover and streaming. */
    val correlationId: String = UUID.randomUUID().toString()
)

data class PendingSkillApproval(
    val id: String,
    val skillId: String,
    val skillName: String,
    val instruction: String,
    val actionKind: ActionKind,
    val risk: ActionRisk,
    val reason: String
)

data class ModelResponse(
    val text: String,
    val providerId: String,
    val pendingApprovals: List<PendingSkillApproval> = emptyList(),
    /** Provider-reported usage only. Null means that the API did not expose this field. */
    val inputTokens: Long? = null,
    val outputTokens: Long? = null,
    /** Correlates this provider result to its host-created inference request. */
    val correlationId: String? = null
)

/** Independent review is advisory; it is not a Skill verifier or a production acceptance receipt. */
data class IndependentReviewResult(
    val primary: ModelResponse,
    val review: ModelResponse?,
    val reviewFailureReason: String? = null
)

sealed class ModelRouteResult {
    data class Available(val provider: ModelProvider) : ModelRouteResult()
    data class Unavailable(val reason: String) : ModelRouteResult()
}

interface ModelProvider {
    val id: String

    /** Canonical HTTPS API hostname; null for on-device providers or unknown endpoints. */
    val endpointOrigin: String? get() = null
    val family: ProviderFamily get() = ProviderFamily.OTHER
    val supportsPersonalData: Boolean

    /** True only when the provider can genuinely interpret attached image bytes. */
    val supportsImages: Boolean get() = false
    /** Exact MIME capability; unsupported providers must never receive raw attachment bytes. */
    fun supportsMedia(mimeType: String): Boolean = false

    /** True only when inference stays on this Android device. */
    val isLocal: Boolean get() = false

    /** Dynamic readiness: cloud credentials or an installed local model are available; local loading may be lazy. */
    val isReady: Boolean get() = true

    suspend fun generate(request: ModelRequest): Result<ModelResponse>
}
