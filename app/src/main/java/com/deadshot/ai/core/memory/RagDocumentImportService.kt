package com.deadshot.ai.core.memory

import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import com.deadshot.ai.core.documents.OfficeArtifactImportEngine
import com.deadshot.ai.core.documents.PdfAttachmentTextExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream

/**
 * Imports owner-selected files into the encrypted local RAG index. Only known,
 * read-only document formats are accepted; imports never execute macros or scripts.
 */
class RagDocumentImportService(
    context: Context,
    private val index: EncryptedRagDocumentIndex
) {
    private val appContext = context.applicationContext

    suspend fun importDocument(uri: Uri): RagDocumentSummary {
        val name = displayName(uri)
        val extension = name.substringAfterLast('.', "").lowercase()
        require(extension in SUPPORTED_EXTENSIONS) {
            "Unsupported document type. Import PDF, DOCX, XLSX, PPTX, CSV, TXT or Markdown."
        }
        val mimeType = appContext.contentResolver.getType(uri)
            ?: MIME_FALLBACK[extension]
            ?: "application/octet-stream"

        val imported = if (extension == "pdf") {
            val file = copyPdfToPrivateCache(uri)
            try {
                PdfAttachmentTextExtractor(appContext).extract(file, name)
            } finally {
                file.delete()
            }
        } else {
            withContext(Dispatchers.IO) {
                val cache = File(appContext.cacheDir, "rag-office-import")
                appContext.contentResolver.openInputStream(uri)?.use { input ->
                    OfficeArtifactImportEngine.importStream(
                        input = input,
                        mimeType = mimeType,
                        fileName = name,
                        cacheDirectory = cache
                    )
                } ?: error("Android could not open the selected document.")
            }
        }
        return index.ingest(
            title = imported.title,
            sourceName = name,
            mimeType = imported.suggestedFormat.mimeType,
            extractedText = imported.body
        )
    }

    private fun displayName(uri: Uri): String {
        val resolver = appContext.contentResolver
        val fromProvider = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
        val fallback = uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        val name = (fromProvider ?: fallback ?: "owner-document.txt")
            .replace(Regex("[\\r\\n\\t\\u0000-\\u001f]"), "_")
            .take(180)
        return name
    }

    private suspend fun copyPdfToPrivateCache(uri: Uri): File = withContext(Dispatchers.IO) {
        val directory = File(appContext.cacheDir, "rag-pdf-import")
        check(directory.isDirectory || directory.mkdirs()) {
            "Private PDF import cache could not be created."
        }
        val target = File.createTempFile("deadshot-rag-", ".pdf", directory)
        try {
            val input = appContext.contentResolver.openInputStream(uri)
                ?: error("Android could not open the selected PDF.")
            input.use { source ->
                BufferedInputStream(source).use { bufferedInput ->
                    BufferedOutputStream(FileOutputStream(target)).use { output ->
                        val buffer = ByteArray(COPY_BUFFER_BYTES)
                        val stat = StatFs(directory.absolutePath)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val count = bufferedInput.read(buffer)
                            if (count < 0) break
                            require(stat.availableBytes >= STORAGE_RESERVE_BYTES + count) {
                                "Not enough free storage to stage this PDF safely."
                            }
                            output.write(buffer, 0, count)
                        }
                        output.flush()
                    }
                }
            }
            require(target.isFile && target.length() > 0L) { "Selected PDF is empty." }
            target
        } catch (failure: Throwable) {
            target.delete()
            throw failure
        }
    }

    private companion object {
        val SUPPORTED_EXTENSIONS = setOf("pdf", "docx", "xlsx", "pptx", "csv", "txt", "md", "markdown")
        const val COPY_BUFFER_BYTES = 32 * 1024
        const val STORAGE_RESERVE_BYTES = 16L * 1024L * 1024L
        val MIME_FALLBACK = mapOf(
            "pdf" to "application/pdf",
            "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "csv" to "text/csv",
            "txt" to "text/plain",
            "md" to "text/markdown",
            "markdown" to "text/markdown"
        )
    }
}
