package com.deadshot.ai.core.workflow

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.system.Os
import com.deadshot.ai.core.brain.DataSensitivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class WorkflowApprovalCheckpoint(
    val checkpoint: WorkflowCheckpoint,
    val sensitivity: DataSensitivity,
    val approvedStepId: String,
    val ownerCommand: String,
    val requestId: String,
    val createdAtEpochMillis: Long,
    val expiresAtEpochMillis: Long,
    val executionInProgress: Boolean,
    val scheduleId: String?
)

/**
 * Keystore-encrypted, single-pending-approval checkpoint.
 *
 * The file contains only a versioned WorkflowCheckpointCodec payload and the
 * owner approval metadata. WorkManager input data and UI state never contain
 * the command, raw step output, credential or bearer token.
 */
class EncryptedWorkflowApprovalStore(context: Context) {
    private val file = File(
        context.applicationContext.filesDir,
        "secure/workflow-approval.v1"
    )

    suspend fun save(
        plan: WorkflowPlan,
        completedSteps: List<WorkflowStepResult>,
        sensitivity: DataSensitivity,
        approvedStepId: String,
        ownerCommand: String,
        requestId: String,
        createdAtEpochMillis: Long,
        expiresAtEpochMillis: Long,
        scheduleId: String? = null
    ) = withContext(Dispatchers.IO) {
        mutex.withLock {
            require(ownerCommand.isNotBlank() && ownerCommand.length <= MAX_OWNER_COMMAND_CHARS) {
                "Workflow approval command is empty or too large."
            }
            require(approvedStepId in plan.steps.map { it.id }) {
                "Workflow approval step is not part of the saved plan."
            }
            require(approvedStepId !in completedSteps.map { it.stepId }) {
                "An approval-pending step cannot already be present in completed checkpoint results."
            }
            val approvedSpec = plan.steps.first { it.id == approvedStepId }
            val completedIds = completedSteps.map { it.stepId }.toSet()
            require(approvedSpec.dependsOn.all { it in completedIds }) {
                "Workflow approval checkpoint is missing a completed dependency."
            }
            require(requestId.matches(REQUEST_ID_PATTERN)) {
                "Workflow approval request ID is invalid."
            }
            require(scheduleId == null || scheduleId.matches(SCHEDULE_ID_PATTERN)) {
                "Workflow approval schedule ID is invalid."
            }
            require(createdAtEpochMillis > 0L &&
                expiresAtEpochMillis > createdAtEpochMillis &&
                expiresAtEpochMillis - createdAtEpochMillis <= MAX_APPROVAL_TTL_MILLIS
            ) {
                "Workflow approval checkpoint lifetime is invalid."
            }
            val workflow = WorkflowCheckpointCodec.encode(plan, completedSteps)
            val document = JSONObject()
                .put("schema_version", SCHEMA_VERSION)
                .put("workflow_checkpoint", workflow)
                .put("sensitivity", sensitivity.name)
                .put("approved_step_id", approvedStepId)
                .put("owner_command", ownerCommand)
                .put("request_id", requestId)
                .put("created_at_epoch_millis", createdAtEpochMillis)
                .put("expires_at_epoch_millis", expiresAtEpochMillis)
                .put("execution_in_progress", false)
                .put("schedule_id", scheduleId ?: JSONObject.NULL)
            require(document.toString().length <= MAX_DOCUMENT_CHARS) {
                "Workflow approval checkpoint exceeds the secure storage limit."
            }
            writeEncrypted(document.toString())
        }
    }

    /**
     * Durably consumes an owner approval before an external side effect begins.
     * A process restart will expose a review-only recovery state, never replay it.
     */
    suspend fun markExecutionStarted(requestId: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            require(file.exists()) { "Saved workflow approval checkpoint was not found." }
            val document = readEncrypted()
            require(keys(document) == EXPECTED_KEYS) {
                "Workflow approval checkpoint contains unsupported fields."
            }
            require(document.optInt("schema_version", -1) == SCHEMA_VERSION) {
                "Workflow approval checkpoint version is not supported."
            }
            val storedRequestId = document.getString("request_id")
            require(storedRequestId.equals(requestId, ignoreCase = true)) {
                "Approval token does not match the encrypted workflow checkpoint."
            }
            require(!document.getBoolean("execution_in_progress")) {
                "This approval has already been consumed; the action will not be replayed."
            }
            require(System.currentTimeMillis() < document.getLong("expires_at_epoch_millis")) {
                "Workflow approval has expired."
            }
            document.put("execution_in_progress", true)
            require(document.toString().length <= MAX_DOCUMENT_CHARS) {
                "Workflow approval checkpoint exceeds the secure storage limit."
            }
            writeEncrypted(document.toString())
        }
    }

    suspend fun load(allowedSkillIds: Set<String>): WorkflowApprovalCheckpoint? =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                if (!file.exists()) return@withLock null
                val document = readEncrypted()
                require(keys(document) == EXPECTED_KEYS) {
                    "Workflow approval checkpoint contains unsupported fields."
                }
                require(document.optInt("schema_version", -1) == SCHEMA_VERSION) {
                    "Workflow approval checkpoint version is not supported."
                }
                val checkpoint = WorkflowCheckpointCodec.decode(
                    document.getString("workflow_checkpoint"),
                    allowedSkillIds
                )
                val approvedStepId = document.getString("approved_step_id")
                val approvedSpec = checkpoint.plan.steps.firstOrNull { it.id == approvedStepId }
                    ?: throw IllegalArgumentException("Workflow approval checkpoint references an unknown step.")
                val completedIds = checkpoint.completedSteps.map { it.stepId }.toSet()
                require(approvedSpec.dependsOn.all { it in completedIds }) {
                    "Workflow approval checkpoint is missing a completed dependency."
                }
                require(approvedStepId !in checkpoint.completedSteps.map { it.stepId }) {
                    "Workflow approval checkpoint step is already marked complete."
                }
                val ownerCommand = document.getString("owner_command")
                require(ownerCommand.isNotBlank() && ownerCommand.length <= MAX_OWNER_COMMAND_CHARS) {
                    "Workflow approval checkpoint command is invalid."
                }
                val requestId = document.getString("request_id")
                require(requestId.matches(REQUEST_ID_PATTERN)) {
                    "Workflow approval checkpoint request ID is invalid."
                }
                val createdAt = document.getLong("created_at_epoch_millis")
                val expiresAt = document.getLong("expires_at_epoch_millis")
                require(createdAt > 0L &&
                    createdAt <= System.currentTimeMillis() + MAX_FUTURE_SKEW_MILLIS &&
                    expiresAt > createdAt &&
                    expiresAt - createdAt <= MAX_APPROVAL_TTL_MILLIS
                ) {
                    "Workflow approval checkpoint lifetime is invalid."
                }
                WorkflowApprovalCheckpoint(
                    checkpoint = checkpoint,
                    sensitivity = DataSensitivity.valueOf(document.getString("sensitivity")),
                    approvedStepId = approvedStepId,
                    ownerCommand = ownerCommand,
                    requestId = requestId,
                    createdAtEpochMillis = createdAt,
                    expiresAtEpochMillis = expiresAt,
                    executionInProgress = document.getBoolean("execution_in_progress"),
                    scheduleId = if (document.isNull("schedule_id")) null else document.getString("schedule_id")
                )
            }
        }

    suspend fun clear() = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (file.exists() && !file.delete()) {
                error("Saved workflow approval checkpoint could not be deleted.")
            }
        }
    }

    private fun readEncrypted(): JSONObject {
        require(file.length() in MIN_ENCRYPTED_BYTES.toLong()..MAX_ENCRYPTED_FILE_BYTES.toLong()) {
            "Encrypted workflow approval file is empty or exceeds the storage limit."
        }
        val bytes = file.readBytes()
        return try {
            require(bytes.size > MIN_ENCRYPTED_BYTES && bytes.size <= MAX_ENCRYPTED_FILE_BYTES &&
                bytes[0].toInt() == FORMAT_VERSION
            ) {
                "Encrypted workflow approval file has an invalid format."
            }
            val buffer = ByteBuffer.wrap(bytes)
            buffer.get()
            val ivLength = buffer.get().toInt() and 0xff
            require(ivLength in 12..16 && buffer.remaining() > ivLength + 16) {
                "Encrypted workflow approval file is truncated."
            }
            val iv = ByteArray(ivLength).also(buffer::get)
            val ciphertext = ByteArray(buffer.remaining()).also(buffer::get)
            try {
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(
                    Cipher.DECRYPT_MODE,
                    key(createIfMissing = false),
                    GCMParameterSpec(128, iv)
                )
                cipher.updateAAD(AAD)
                val plaintext = cipher.doFinal(ciphertext)
                try {
                    JSONObject(String(plaintext, Charsets.UTF_8))
                } finally {
                    plaintext.fill(0)
                }
            } finally {
                iv.fill(0)
                ciphertext.fill(0)
            }
        } finally {
            bytes.fill(0)
        }
    }

    private fun writeEncrypted(value: String) {
        val plaintext = value.toByteArray(Charsets.UTF_8)
        var temporary: File? = null
        try {
            require(plaintext.size <= MAX_ENCRYPTED_FILE_BYTES - 64) {
                "Workflow approval checkpoint exceeds the encrypted storage limit."
            }
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key(createIfMissing = !file.exists()))
            cipher.updateAAD(AAD)
            val ciphertext = cipher.doFinal(plaintext)
            try {
                val bytes = ByteBuffer.allocate(2 + cipher.iv.size + ciphertext.size)
                    .put(FORMAT_VERSION.toByte())
                    .put(cipher.iv.size.toByte())
                    .put(cipher.iv)
                    .put(ciphertext)
                    .array()
                try {
                    require(bytes.size <= MAX_ENCRYPTED_FILE_BYTES) {
                        "Encrypted workflow approval file exceeds the storage limit."
                    }
                    val parent = file.parentFile ?: error("Workflow approval storage directory is unavailable.")
                    if (!parent.exists() && !parent.mkdirs()) {
                        error("Workflow approval storage directory could not be created.")
                    }
                    val temp = File.createTempFile("." + file.name + ".", ".tmp", parent)
                    temporary = temp
                    FileOutputStream(temp).use { output ->
                        output.write(bytes)
                        output.fd.sync()
                    }
                    Os.rename(temp.absolutePath, file.absolutePath)
                } finally {
                    bytes.fill(0)
                }
            } finally {
                ciphertext.fill(0)
            }
        } finally {
            plaintext.fill(0)
            temporary?.let { if (it.exists()) it.delete() }
        }
    }

    private fun key(createIfMissing: Boolean): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        check(createIfMissing || !file.exists()) {
            "The Android Keystore key for the saved workflow approval is missing; refusing to replace it."
        }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun keys(json: JSONObject): Set<String> {
        val result = mutableSetOf<String>()
        val iterator = json.keys()
        while (iterator.hasNext()) result += iterator.next()
        return result
    }

    private companion object {
        // One lock protects the singleton approval file across store instances.
        val mutex = Mutex()
        const val SCHEMA_VERSION = 2
        const val FORMAT_VERSION = 1
        const val KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "deadshot.workflow-approval.v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val MAX_OWNER_COMMAND_CHARS = 12_000
        const val MAX_DOCUMENT_CHARS = 1_000_000
        const val MAX_ENCRYPTED_FILE_BYTES = MAX_DOCUMENT_CHARS * 4 + 64
        const val MAX_APPROVAL_TTL_MILLIS = 5L * 60L * 1_000L
        const val MAX_FUTURE_SKEW_MILLIS = 30_000L
        const val MIN_ENCRYPTED_BYTES = 30
        val REQUEST_ID_PATTERN = Regex("^[a-fA-F0-9]{64}$")
        val SCHEDULE_ID_PATTERN = Regex("^[A-Za-z0-9._-]{8,80}$")
        val EXPECTED_KEYS = setOf(
            "schema_version",
            "workflow_checkpoint",
            "sensitivity",
            "approved_step_id",
            "owner_command",
            "request_id",
            "created_at_epoch_millis",
            "expires_at_epoch_millis",
            "execution_in_progress",
            "schedule_id"
        )
        val AAD = "DEADSHOT_WORKFLOW_APPROVAL_V1".toByteArray(Charsets.UTF_8)
    }
}
