package com.deadshot.ai.core.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID
import com.deadshot.ai.core.documents.ImportedOfficeDocument
import com.deadshot.ai.core.documents.OfficeArtifactImportEngine
import com.deadshot.ai.core.brain.ModelMedia

/**
 * File-backed attachment persistence.
 *
 * Content bytes stay in app-private storage; Room stores only metadata and a relative file name.
 * Imports are streamed, cancellation-aware, SHA-256 verified at write time and committed through
 * a temporary file rename before the metadata row is inserted. No arbitrary upload-byte ceiling
 * is imposed; the store preserves a dynamic free-space reserve instead.
 */

internal fun attachmentStorageReserveBytes(availableBytes: Long): Long =
    if (availableBytes <= 0L) ChatAttachmentStore.STORAGE_RESERVE_BYTES
    else maxOf(ChatAttachmentStore.STORAGE_RESERVE_BYTES, availableBytes / 1_000L)

internal fun hasAttachmentStorageHeadroom(availableBytes: Long, incomingChunkBytes: Long): Boolean {
    if (availableBytes <= 0L || incomingChunkBytes <= 0L) return false
    val reserveBytes = attachmentStorageReserveBytes(availableBytes)
    return availableBytes > reserveBytes && incomingChunkBytes < availableBytes - reserveBytes
}

class ChatAttachmentStore(
    context: Context,
    private val dao: ChatAttachmentDao
) {
    private val appContext = context.applicationContext
    private val directory = File(appContext.filesDir, DIRECTORY_NAME)
    private val fileMutex = Mutex()

    suspend fun importUri(messageId: String, uri: Uri): ChatAttachmentEntity =
        withContext(Dispatchers.IO) {
            val displayName = appContext.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) cursor.getString(index) else null
                } else null
            } ?: "attachment"
            val mimeType = appContext.contentResolver.getType(uri)
                ?: "application/octet-stream"
            val input = appContext.contentResolver.openInputStream(uri)
                ?: throw IllegalArgumentException("Android could not open the selected attachment.")
            try {
                fileMutex.withLock {
                    importStreamInternal(messageId, displayName, mimeType, input)
                }
            } catch (failure: Throwable) {
                runCatching { input.close() }
                throw failure
            }
        }

    /**
     * Imports a selected multi-file batch atomically from the chat's perspective. Cancellation
     * cannot interrupt cleanup of blobs already committed earlier in the batch.
     */
    suspend fun importUris(messageId: String, uris: List<Uri>): List<ChatAttachmentEntity> {
        require(messageId.isNotBlank()) { "Attachment batch requires a persisted chat message." }
        require(uris.isNotEmpty()) { "Attachment batch is empty." }
        val imported = mutableListOf<ChatAttachmentEntity>()
        try {
            for (uri in uris) {
                currentCoroutineContext().ensureActive()
                imported += importUri(messageId, uri)
            }
            return imported
        } catch (failure: Throwable) {
            withContext(NonCancellable) {
                try {
                    deleteForMessage(messageId)
                } catch (cleanupFailure: Throwable) {
                    failure.addSuppressed(cleanupFailure)
                }
            }
            throw failure
        }
    }

    /**
     * Copies the exact, integrity-checked attachments from one chat turn to another.
     * The source turn remains untouched. A failed or cancelled copy rolls back only the
     * target turn's new metadata and blobs before the exception escapes.
     */
    suspend fun copyForMessage(
        sourceMessageId: String,
        targetMessageId: String
    ): List<ChatAttachmentEntity> = withContext(Dispatchers.IO) {
        require(sourceMessageId.isNotBlank() && targetMessageId.isNotBlank()) {
            "Attachment copy requires source and target chat messages."
        }
        require(sourceMessageId != targetMessageId) {
            "Attachment retry must create a new chat message."
        }
        fileMutex.withLock {
            val originals = dao.listForMessage(sourceMessageId)
            require(originals.isNotEmpty()) {
                "The original chat turn has no saved attachments to retry."
            }
            try {
                buildList {
                    for (original in originals) {
                        currentCoroutineContext().ensureActive()
                        val copied = openVerifiedFile(original).use { input ->
                            importStreamInternal(
                                messageId = targetMessageId,
                                displayName = original.displayName,
                                mimeType = original.mimeType,
                                input = input
                            )
                        }
                        require(
                            copied.sizeBytes == original.sizeBytes &&
                                copied.sha256.equals(original.sha256, ignoreCase = true)
                        ) {
                            "A copied attachment did not match the original SHA-256 and size."
                        }
                        add(copied)
                    }
                }
            } catch (failure: Throwable) {
                withContext(NonCancellable) {
                    try {
                        val targetAttachments = dao.listForMessage(targetMessageId)
                        dao.deleteForMessage(targetMessageId)
                        targetAttachments.forEach { attachment ->
                            runCatching {
                                val file = resolveOwnedFile(attachment.relativePath)
                                if (file.exists()) check(file.delete()) {
                                    "Could not remove an incomplete retry attachment copy."
                                }
                            }.onFailure(failure::addSuppressed)
                        }
                    } catch (cleanupFailure: Throwable) {
                        failure.addSuppressed(cleanupFailure)
                    }
                }
                throw failure
            }
        }
    }

    suspend fun importStream(
        messageId: String,
        displayName: String,
        mimeType: String,
        input: InputStream
    ): ChatAttachmentEntity = withContext(Dispatchers.IO) {
        try {
            fileMutex.withLock {
                importStreamInternal(messageId, displayName, mimeType, input)
            }
        } catch (failure: Throwable) {
            runCatching { input.close() }
            throw failure
        }
    }

    private suspend fun importStreamInternal(
        messageId: String,
        displayName: String,
        mimeType: String,
        input: InputStream
    ): ChatAttachmentEntity {
        require(messageId.isNotBlank()) { "Attachment must belong to a persisted chat message." }
        require(directory.exists() || directory.mkdirs()) {
            "Could not create the app-private attachment directory."
        }

        val id = UUID.randomUUID().toString()
        val temporary = File(directory, ".$id.pending")
        val finalFile = File(directory, "$id.blob")
        val digest = MessageDigest.getInstance("SHA-256")
        var sizeBytes = 0L

        try {
            input.use { source ->
                FileOutputStream(temporary, false).buffered(BUFFER_BYTES).use { sink ->
                    val buffer = ByteArray(BUFFER_BYTES)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = source.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        val available = directory.usableSpace
                        require(hasAttachmentStorageHeadroom(available, read.toLong())) {
                            "Attachment import stopped to preserve free device storage."
                        }
                        digest.update(buffer, 0, read)
                        sink.write(buffer, 0, read)
                        sizeBytes += read
                    }
                    sink.flush()
                }
            }

            require(sizeBytes > 0L) { "The selected attachment is empty." }
            currentCoroutineContext().ensureActive()
            check(temporary.renameTo(finalFile)) {
                "Could not atomically commit the imported attachment file."
            }

            val safeName = displayName
                .replace(Regex("[\\\\/\\u0000-\\u001F]"), "_")
                .trim()
                .take(MAX_DISPLAY_NAME_CHARS)
                .ifBlank { "attachment" }
            val metadata = ChatAttachmentEntity(
                id = id,
                messageId = messageId,
                displayName = safeName,
                mimeType = mimeType.trim().lowercase().take(MAX_MIME_TYPE_CHARS),
                sizeBytes = sizeBytes,
                sha256 = digest.digest().joinToString("") { "%02x".format(it) },
                relativePath = finalFile.name,
                createdAt = System.currentTimeMillis()
            )
            try {
                dao.insert(metadata)
            } catch (failure: Exception) {
                finalFile.delete()
                throw failure
            }
            return metadata
        } finally {
            temporary.delete()
        }
    }

    suspend fun listForMessage(messageId: String): List<ChatAttachmentEntity> =
        dao.listForMessage(messageId)

    /**
     * Remove temporary imports and unreferenced blobs after a process death between file commit
     * and Room insertion. Every referenced attachment is preserved.
     */
    suspend fun reconcileOrphanFiles() = withContext(Dispatchers.IO) {
        fileMutex.withLock {
            if (!directory.exists()) return@withLock
            val tracked = dao.listAll().map { it.relativePath }.toSet()
            directory.listFiles()?.forEach { file ->
                val abandoned = file.name.endsWith(".pending") ||
                    (file.name.endsWith(".blob") && file.name !in tracked)
                if (abandoned && file.exists()) {
                    check(file.delete()) { "Could not clean an interrupted attachment import." }
                }
            }
        }
    }

    suspend fun open(attachment: ChatAttachmentEntity): InputStream = withContext(Dispatchers.IO) {
        fileMutex.withLock { openVerifiedFile(attachment) }
    }

    private fun openVerifiedFile(attachment: ChatAttachmentEntity): FileInputStream {
        val file = resolveOwnedFile(attachment.relativePath)
        require(file.isFile && file.length() == attachment.sizeBytes) {
            "The attachment file is missing or has changed."
        }
        require(sha256(file).equals(attachment.sha256, ignoreCase = true)) {
            "The attachment failed its SHA-256 integrity check."
        }
        return FileInputStream(file)
    }

    /**
     * Returns an integrity-checked file reference without materializing media bytes in memory.
     * Gemini Files API receives the source through bounded resumable upload chunks.
     */
    suspend fun referenceMedia(attachment: ChatAttachmentEntity): ModelMedia = withContext(Dispatchers.IO) {
        fileMutex.withLock {
            val file = resolveOwnedFile(attachment.relativePath)
            require(file.isFile && file.length() == attachment.sizeBytes) {
                "The attachment file is missing or has changed."
            }
            require(sha256(file).equals(attachment.sha256, ignoreCase = true)) {
                "The attachment failed its SHA-256 integrity check."
            }
            val mimeType = normalizedMediaMimeType(attachment)
            require(mimeType in ModelMedia.SUPPORTED_MIME_TYPES) {
                "This file type is stored, but there is no verified provider media mapping for $mimeType."
            }
            ModelMedia.fromPrivateFile(
                mimeType = mimeType,
                file = file,
                sizeBytes = attachment.sizeBytes,
                sha256 = attachment.sha256,
                displayName = attachment.displayName
            )
        }
    }

    /** Source-compatible alias; callers receive a file reference, not a copied byte array. */
    suspend fun readMedia(attachment: ChatAttachmentEntity): ModelMedia =
        referenceMedia(attachment)

    private fun normalizedMediaMimeType(attachment: ChatAttachmentEntity): String {
        val supplied = attachment.mimeType.trim().lowercase()
        if (supplied in ModelMedia.SUPPORTED_MIME_TYPES) return supplied
        return when (attachment.displayName.substringAfterLast('.', "").lowercase()) {
            "pdf" -> "application/pdf"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "odt" -> "application/vnd.oasis.opendocument.text"
            "ods" -> "application/vnd.oasis.opendocument.spreadsheet"
            "odp" -> "application/vnd.oasis.opendocument.presentation"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "heic" -> "image/heic"
            "heif" -> "image/heif"
            "wav" -> "audio/wav"
            "mp3" -> "audio/mp3"
            "aac" -> "audio/x-aac"
            "flac" -> "audio/flac"
            "m4a" -> "audio/m4a"
            "mpga" -> "audio/mpga"
            "ogg" -> "audio/ogg"
            "pcm" -> "audio/pcm"
            "mp4" -> if (supplied.startsWith("audio/")) "audio/mp4" else "video/mp4"
            "mov" -> "video/quicktime"
            "mpeg", "mpg" -> "video/mpeg"
            "avi" -> "video/avi"
            "flv" -> "video/x-flv"
            "webm" -> "video/webm"
            "wmv" -> "video/wmv"
            "3gp" -> "video/3gpp"
            else -> supplied
        }
    }

    /** Extract supported text documents from the verified private copy, never from a stale URI. */
    suspend fun extractText(
        attachment: ChatAttachmentEntity
    ): ImportedOfficeDocument = withContext(Dispatchers.IO) {
        fileMutex.withLock {
            val file = resolveOwnedFile(attachment.relativePath)
            require(file.isFile && file.length() == attachment.sizeBytes) {
                "The attachment file is missing or has changed."
            }
            require(sha256(file).equals(attachment.sha256, ignoreCase = true)) {
                "The attachment failed its SHA-256 integrity check."
            }
            val isPdf = attachment.mimeType.equals("application/pdf", ignoreCase = true) ||
                attachment.displayName.substringAfterLast('.', "").equals("pdf", ignoreCase = true)
            if (isPdf) {
                com.deadshot.ai.core.documents.PdfAttachmentTextExtractor(appContext)
                    .extract(file, attachment.displayName)
            } else {
                openVerifiedFile(attachment).use { input ->
                    val operationContext = currentCoroutineContext()
                    OfficeArtifactImportEngine.importStream(
                        input = input,
                        mimeType = attachment.mimeType,
                        fileName = attachment.displayName,
                        cacheDirectory = appContext.cacheDir,
                        storageReserveBytes = attachmentStorageReserveBytes(appContext.cacheDir.usableSpace),
                        isCancelled = { !operationContext.isActive }
                    )
                }
            }
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(BUFFER_BYTES)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    suspend fun delete(attachmentId: String): Boolean = withContext(Dispatchers.IO) {
        fileMutex.withLock {
            val attachment = dao.findById(attachmentId) ?: return@withLock false
            val file = resolveOwnedFile(attachment.relativePath)
            // Remove the reference first. If the process dies before the blob is deleted,
            // startup reconciliation can safely remove the now-unreferenced file. Deleting
            // the file first could leave a durable Room row pointing at missing content.
            dao.deleteById(attachmentId)
            if (file.exists()) {
                check(file.delete()) { "Attachment metadata was removed, but its private blob could not be deleted; startup reconciliation will retry." }
            }
            true
        }
    }

    suspend fun deleteForMessage(messageId: String) = withContext(Dispatchers.IO) {
        fileMutex.withLock {
            val attachments = dao.listForMessage(messageId)
            // Commit metadata deletion before unlinking files so a process death can only
            // leave harmless orphan blobs, never message attachments with missing payloads.
            dao.deleteForMessage(messageId)
            attachments.forEach { attachment ->
                val file = resolveOwnedFile(attachment.relativePath)
                if (file.exists()) {
                    check(file.delete()) { "Attachment metadata was removed, but a private blob could not be deleted; startup reconciliation will retry." }
                }
            }
        }
    }

    private fun resolveOwnedFile(relativePath: String): File {
        require(relativePath.matches(Regex("^[A-Za-z0-9-]+\\.blob$"))) {
            "Attachment metadata contains an invalid private file name."
        }
        val root = directory.canonicalFile
        val file = File(directory, relativePath).canonicalFile
        require(file.parentFile == root) { "Attachment path escaped private storage." }
        return file
    }

    companion object {
        const val STORAGE_RESERVE_BYTES = 16L * 1024L * 1024L
        private const val DIRECTORY_NAME = "chat-attachments"
        private const val BUFFER_BYTES = 64 * 1024
        private const val MAX_DISPLAY_NAME_CHARS = 180
        private const val MAX_MIME_TYPE_CHARS = 160
    }
}
