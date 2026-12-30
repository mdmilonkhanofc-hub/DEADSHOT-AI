package com.deadshot.ai.core.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.AtomicMoveNotSupportedException
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class ArtifactWriteStatus { CREATED, UPDATED, REPLAYED }

data class ArtifactWriteRequest(
    val relativePath: String,
    val bytes: ByteArray,
    /** Required for updates; createOnly=true is required for first creation. */
    val expectedSha256: String? = null,
    val createOnly: Boolean = false,
    /** Stable owner/mission-generated key. Reusing it with different bytes is rejected. */
    val idempotencyKey: String
)

data class ArtifactWriteReceipt(
    val relativePath: String,
    val sha256: String,
    val previousSha256: String?,
    val status: ArtifactWriteStatus,
    val committedAtEpochMillis: Long
)

/**
 * Single commit boundary for app-owned generated artifacts.
 *
 * Callers cannot choose absolute paths, traverse outside the app-owned root, follow symlinked
 * parents, silently overwrite a different file revision, or retry an external side effect.
 * A per-artifact mutex serializes writes in this process. Expected SHA-256 is optimistic
 * concurrency control across processes/restarts. Each file and idempotency receipt is written
 * to a same-directory temporary file, fsynced, then atomically renamed.
 *
 * This service is for ordinary app-owned artifacts only. Room databases, Android Keystore
 * vaults, Creator timeline stores, Board/Debate stores and provider configuration retain
 * their dedicated transactional/encrypted persistence implementations.
 */
class AtomicArtifactWriter(
    rootDirectory: File,
    private val maxArtifactBytes: Int = DEFAULT_MAX_ARTIFACT_BYTES
) {
    private val root = rootDirectory.canonicalFile
    private val receiptDirectory = File(root, RECEIPT_DIRECTORY).apply {
        check(isDirectory || mkdirs()) { "Cannot create artifact receipt directory." }
    }
    private val processLockDirectory = File(root, PROCESS_LOCK_DIRECTORY).apply {
        check(isDirectory || mkdirs()) { "Cannot create artifact process-lock directory." }
    }
    private val artifactLocks = ConcurrentHashMap<String, Mutex>()
    private val idempotencyLocks = ConcurrentHashMap<String, Mutex>()

    init {
        require(maxArtifactBytes in 1..MAX_ALLOWED_ARTIFACT_BYTES)
        check(root.isDirectory || root.mkdirs()) { "Cannot create artifact root directory." }
        check(isWithinRoot(receiptDirectory.canonicalFile)) {
            "Artifact receipt directory resolves outside the configured root."
        }
        check(isWithinRoot(processLockDirectory.canonicalFile)) {
            "Artifact lock directory resolves outside the configured root."
        }
    }

    suspend fun write(request: ArtifactWriteRequest): ArtifactWriteReceipt =
        withContext(Dispatchers.IO) {
            validateRequest(request)
            val path = request.relativePath
            val idemHash = sha256(request.idempotencyKey.toByteArray(Charsets.UTF_8))
            val idemLock = idempotencyLocks.getOrPut(idemHash) { Mutex() }
            idemLock.withLock {
                val artifactLock = artifactLocks.getOrPut(path) { Mutex() }
                artifactLock.withLock {
                    val artifactLockHash = sha256(path.toByteArray(Charsets.UTF_8))
                    withProcessLock(File(processLockDirectory, "idem-$idemHash.lock")) {
                        withProcessLock(File(processLockDirectory, "artifact-$artifactLockHash.lock")) {
                            commitLocked(request, idemHash)
                        }
                    }
                }
            }
        }

    private fun commitLocked(
        request: ArtifactWriteRequest,
        idempotencyHash: String
    ): ArtifactWriteReceipt {
        val target = resolveTarget(request.relativePath)
        val outputHash = sha256(request.bytes)
        val receiptFile = File(receiptDirectory, "$idempotencyHash.json")
        val existingReceipt = readReceipt(receiptFile)
        if (existingReceipt != null) {
            require(existingReceipt.optString("relativePath") == request.relativePath &&
                existingReceipt.optString("outputSha256") == outputHash
            ) {
                "Idempotency key was already used for a different artifact path or content."
            }
            val currentHash = if (target.isFile) sha256(target.readBytes()) else null
            check(currentHash == outputHash) {
                "The previously committed artifact has changed. Refusing to replay an old write."
            }
            return ArtifactWriteReceipt(
                request.relativePath,
                outputHash,
                existingReceipt.optString("previousSha256").takeIf { it.isNotBlank() && it != "null" },
                ArtifactWriteStatus.REPLAYED,
                existingReceipt.optLong("committedAtEpochMillis")
            )
        }

        val existed = target.exists()
        require(!existed || target.isFile) { "Artifact target is not a regular file." }
        val previousHash = if (existed) sha256(target.readBytes()) else null

        // A crash may occur after the artifact rename but before its idempotency receipt.
        // Reconcile only when the exact intended bytes are already present.
        if (previousHash == outputHash) {
            writeReceipt(
                receiptFile,
                request.relativePath,
                outputHash,
                previousHash
            )
            return ArtifactWriteReceipt(
                request.relativePath,
                outputHash,
                previousHash,
                ArtifactWriteStatus.REPLAYED,
                System.currentTimeMillis()
            )
        }

        if (request.createOnly) {
            check(!existed) { "Artifact already exists. Refusing to overwrite it in create-only mode." }
        } else {
            val expected = requireNotNull(request.expectedSha256) {
                "An expected SHA-256 is required before updating an existing artifact."
            }
            check(existed) { "Artifact does not exist at the expected revision." }
            check(previousHash == expected.lowercase()) {
                "Artifact revision conflict. The current file changed since it was read."
            }
        }

        val parent = target.parentFile ?: error("Artifact parent directory is unavailable.")
        check(parent.isDirectory || parent.mkdirs()) { "Artifact directory could not be created." }
        check(isWithinRoot(parent.canonicalFile)) { "Artifact directory resolves outside the allowed root." }
        check(!target.exists() || !Files.isSymbolicLink(target.toPath())) {
            "Symlink targets are not allowed for artifact writes."
        }

        writeFileAtomically(target, request.bytes)
        val committedHash = sha256(target.readBytes())
        check(committedHash == outputHash) {
            "Artifact read-back digest did not match the intended content."
        }
        val committedAt = System.currentTimeMillis()
        writeReceipt(receiptFile, request.relativePath, outputHash, previousHash, committedAt)
        return ArtifactWriteReceipt(
            request.relativePath,
            outputHash,
            previousHash,
            if (existed) ArtifactWriteStatus.UPDATED else ArtifactWriteStatus.CREATED,
            committedAt
        )
    }

    private fun withProcessLock(lockFile: File, block: () -> ArtifactWriteReceipt): ArtifactWriteReceipt {
        FileOutputStream(lockFile, true).channel.use { channel ->
            val lock = try {
                channel.tryLock()
            } catch (_: OverlappingFileLockException) {
                null
            } ?: throw IllegalStateException(
                "Artifact is currently being committed by another process. No write was attempted."
            )
            lock.use { return block() }
        }
    }

    private fun resolveTarget(relativePath: String): File {
        val segments = relativePath.split('/')
        require(segments.isNotEmpty() && segments.all {
            it.isNotBlank() && it != "." && it != ".." &&
                SEGMENT.matches(it) && !it.equals(RECEIPT_DIRECTORY, ignoreCase = true)
        }) { "Artifact path contains an invalid or reserved segment." }
        require(!relativePath.startsWith('/') && !relativePath.contains('\\')) {
            "Artifact path must be relative and use forward slashes."
        }
        val target = File(root, relativePath).canonicalFile
        check(isWithinRoot(target)) { "Artifact path resolves outside the configured root." }
        return target
    }

    private fun isWithinRoot(file: File): Boolean {
        val rootPath = root.path
        val candidate = file.path
        return candidate == rootPath || candidate.startsWith(rootPath + File.separator)
    }

    private fun validateRequest(request: ArtifactWriteRequest) {
        require(request.bytes.isNotEmpty() && request.bytes.size <= maxArtifactBytes) {
            "Artifact content is empty or exceeds the configured write budget."
        }
        require(request.idempotencyKey.length in 16..200 &&
            request.idempotencyKey.none { it.isISOControl() }) {
            "Artifact idempotency key is invalid."
        }
        require(request.createOnly.xor(request.expectedSha256 != null)) {
            "Choose exactly one write mode: createOnly or expectedSha256 update."
        }
        request.expectedSha256?.let {
            require(SHA256_PATTERN.matches(it)) { "Expected artifact SHA-256 is invalid." }
        }
        resolveTarget(request.relativePath)
    }

    private fun writeFileAtomically(target: File, bytes: ByteArray) {
        val parent = target.parentFile ?: error("Artifact parent directory is unavailable.")
        val temp = File(parent, ".${target.name}.${UUID.randomUUID()}.tmp")
        try {
            FileOutputStream(temp).use { output ->
                output.write(bytes)
                output.fd.sync()
            }
            try {
                Files.move(
                    temp.toPath(),
                    target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
                )
            } catch (unsupported: AtomicMoveNotSupportedException) {
                throw IllegalStateException(
                    "This filesystem does not support atomic artifact replacement; no non-atomic fallback was attempted.",
                    unsupported
                )
            }
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    private fun writeReceipt(
        file: File,
        relativePath: String,
        outputHash: String,
        previousHash: String?,
        committedAt: Long = System.currentTimeMillis()
    ) {
        val json = JSONObject()
            .put("version", RECEIPT_VERSION)
            .put("relativePath", relativePath)
            .put("outputSha256", outputHash)
            .put("previousSha256", previousHash)
            .put("committedAtEpochMillis", committedAt)
        writeFileAtomically(file, json.toString().toByteArray(Charsets.UTF_8))
    }

    private fun readReceipt(file: File): JSONObject? {
        if (!file.exists()) return null
        check(file.isFile && !Files.isSymbolicLink(file.toPath())) {
            "Artifact idempotency receipt is not a regular file."
        }
        val json = JSONObject(file.readText(Charsets.UTF_8))
        require(json.optInt("version") == RECEIPT_VERSION) {
            "Artifact idempotency receipt has an unsupported format."
        }
        return json
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }

    companion object {
        const val DEFAULT_MAX_ARTIFACT_BYTES = 32 * 1024 * 1024
        const val MAX_ALLOWED_ARTIFACT_BYTES = 128 * 1024 * 1024
        private const val RECEIPT_DIRECTORY = ".deadshot-receipts"
        private const val PROCESS_LOCK_DIRECTORY = ".deadshot-locks"
        private const val RECEIPT_VERSION = 1
        private val SEGMENT = Regex("[A-Za-z0-9][A-Za-z0-9._ -]{0,119}")
        private val SHA256_PATTERN = Regex("^[a-fA-F0-9]{64}$")
    }
}
