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

internal data class ResolvedRagImportFormat(
    val originalName: String,
    val parserFileName: String,
    val extension: String,
    val mimeType: String
)

/** Resolves providers that return MIME metadata but omit a filename extension. */
internal object RagImportFormatResolver {
    private val mimeToExtension = mapOf(
        "application/pdf" to "pdf",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to "docx",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" to "xlsx",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation" to "pptx",
        "text/csv" to "csv",
        "application/csv" to "csv",
        "text/plain" to "txt",
        "text/markdown" to "md",
        "text/x-markdown" to "md"
    )

    private val extensionToMime = mapOf(
        "pdf" to "application/pdf",
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "csv" to "text/csv",
        "txt" to "text/plain",
        "md" to "text/markdown",
        "markdown" to "text/markdown"
    )

    private val supportedExtensions = extensionToMime.keys

    fun resolve(fileName: String, providerMimeType: String?): ResolvedRagImportFormat {
        val safeName = fileName
            .replace(Regex("[\\r\\n\\t\\u0000-\\u001f]"), "_")
            .substringAfterLast('/')
            .take(180)
            .ifBlank { "owner-document" }
        val providerMime = providerMimeType.orEmpty().substringBefore(';').trim().lowercase()
        val givenExtension = safeName.substringAfterLast('.', "").lowercase()
        val extension = when {
            givenExtension in supportedExtensions -> givenExtension
            providerMime in mimeToExtension -> mimeToExtension.getValue(providerMime)
            else -> error(
                "Unsupported document type. Import PDF, DOCX, XLSX, PPTX, CSV, TXT or Markdown."
            )
        }
        val parserName = if (givenExtension in supportedExtensions) safeName
        else "$safeName.$extension"
        val mimeType = providerMime
            .takeUnless { it.isBlank() || it == "application/octet-stream" || it == "binary/octet-stream" }
            ?: extensionToMime.getValue(extension)
        return ResolvedRagImportFormat(
            originalName = safeName,
            parserFileName = parserName,
            extension = extension,
            mimeType = mimeType
        )
    }
}

/**
 * Imports owner-selected files into the encrypted local RAG index. Only known,
 * read-only document formats are accepted; imports never execute macros or scripts.
 * ContentResolver metadata queries and all parsing/OCR are dispatched to IO.
 */
class RagDocumentImportService(
    context: Context,
    private val index: EncryptedRagDocumentIndex
) {
    private val appContext = context.applicationContext

    suspend fun importDocument(
        uri: Uri,
        scope: RagDocumentScope = RagDocumentScope.OWNER,
        scopeId: String? = null,
        tags: Set<String> = emptySet()
    ): RagDocumentSummary {
        val format = withContext(Dispatchers.IO) {
            val rawName = displayName(uri)
            val providerMimeType = runCatching {
                appContext.contentResolver.getType(uri)
            }.getOrNull()
            RagImportFormatResolver.resolve(rawName, providerMimeType)
        }

        val imported = if (format.extension == "pdf") {
            val file = copyPdfToPrivateCache(uri)
            try {
                withContext(Dispatchers.IO) {
                    PdfAttachmentTextExtractor(appContext).extract(file, format.parserFileName)
                }
            } finally {
                file.delete()
            }
        } else {
            withContext(Dispatchers.IO) {
                val cache = File(appContext.cacheDir, "rag-office-import")
                appContext.contentResolver.openInputStream(uri)?.use { input ->
                    OfficeArtifactImportEngine.importStream(
                        input = input,
                        mimeType = format.mimeType,
                        fileName = format.parserFileName,
                        cacheDirectory = cache
                    )
                } ?: error("Android could not open the selected document.")
            }
        }
        return index.ingest(
            title = imported.title,
            sourceName = format.originalName,
            mimeType = format.mimeType,
            extractedText = imported.body,
            scope = scope,
            scopeId = scopeId,
            tags = tags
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
        return fromProvider ?: fallback ?: "owner-document"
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
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val count = bufferedInput.read(buffer)
                            if (count < 0) break
                            if (count == 0) continue
                            val available = StatFs(directory.absolutePath).availableBytes
                            require(available - count >= STORAGE_RESERVE_BYTES) {
                                "Not enough free storage to stage this PDF while preserving the device reserve."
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
        const val COPY_BUFFER_BYTES = 32 * 1024
        const val STORAGE_RESERVE_BYTES = 16L * 1024L * 1024L
    }
}
