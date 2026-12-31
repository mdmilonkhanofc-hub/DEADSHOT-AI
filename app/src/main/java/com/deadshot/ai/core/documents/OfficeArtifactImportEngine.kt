package com.deadshot.ai.core.documents

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.io.InterruptedIOException
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.zip.ZipInputStream

data class ImportedOfficeDocument(
    val title: String,
    val body: String,
    val suggestedFormat: OfficeArtifactFormat
)

/**
 * File-backed Office Open XML importer.
 *
 * The compressed input archive is never materialized as one ByteArray and there is
 * no arbitrary total archive-byte limit. Only the OOXML parts needed by the read-only
 * importer are staged to a private temporary directory. Every copy is streamed with
 * a fixed-size buffer, storage reserve checks, path validation and deterministic cleanup.
 *
 * The editor still has a bounded text/row/cell model. Those are output/control-plane
 * limits, not an upload-byte ceiling. Formulas are imported as literal text and never
 * evaluated. PDF import remains unavailable until a real, licensed extraction engine
 * is registered.
 */
object OfficeArtifactImportEngine {
    const val MAX_ZIP_ENTRIES = 1_024
    const val MAX_STAGED_PARTS = 2
    const val MAX_TEXT_BUFFER_CHARS = OfficeArtifactEngine.MAX_SPREADSHEET_CSV_CHARS
    const val MAX_SHARED_STRING_CHARS = OfficeArtifactEngine.MAX_SPREADSHEET_CSV_CHARS
    const val STORAGE_RESERVE_BYTES = 16L * 1024L * 1024L
    private const val BUFFER_BYTES = 32 * 1024
    private const val TEMP_DIRECTORY_PREFIX = "deadshot-office-import-"

    /**
     * Compatibility entry point for existing tests and small in-memory callers.
     * The production Android picker uses [importStream] directly from ContentResolver.
     */
    fun importBytes(
        bytes: ByteArray,
        mimeType: String?,
        fileName: String
    ): ImportedOfficeDocument {
        require(bytes.isNotEmpty()) { "The selected document is empty." }
        val tempRoot = File(System.getProperty("java.io.tmpdir") ?: ".", "deadshot-office-tests")
        return ByteArrayInputStream(bytes).use { input ->
            importStream(input, mimeType, fileName, tempRoot)
        }
    }

    /**
     * Imports a content stream without imposing a fixed input byte ceiling.
     * The caller owns and closes [input]. All staged OOXML parts are deleted before return.
     */
    fun importStream(
        input: InputStream,
        mimeType: String?,
        fileName: String,
        cacheDirectory: File,
        storageReserveBytes: Long = STORAGE_RESERVE_BYTES,
        isCancelled: () -> Boolean = { Thread.currentThread().isInterrupted }
    ): ImportedOfficeDocument {
        require(storageReserveBytes >= 0L) { "Storage reserve cannot be negative." }
        require(cacheDirectory.exists() || cacheDirectory.mkdirs()) {
            "The private document-import cache is unavailable."
        }
        require(cacheDirectory.isDirectory && cacheDirectory.canWrite()) {
            "The private document-import cache is not writable."
        }

        val extension = fileName.substringAfterLast('.', "").lowercase()
        val mime = mimeType.orEmpty().lowercase()
        val title = fileName.substringBeforeLast('.', fileName)
            .replace(Regex("\\s+"), " ")
            .take(180)
            .ifBlank { "Imported document" }

        return when {
            extension == "docx" || mime == OfficeArtifactFormat.DOCX.mimeType ->
                withStagedPackage(input, cacheDirectory, storageReserveBytes, isCancelled) { parts ->
                    val documentXml = requireNotNull(parts["word/document.xml"]) {
                        "The DOCX package has no readable word/document.xml part."
                    }
                    ImportedOfficeDocument(
                        title = title,
                        body = parseDocx(FileInputStream(documentXml), isCancelled),
                        suggestedFormat = OfficeArtifactFormat.DOCX
                    )
                }
            extension == "xlsx" || mime == OfficeArtifactFormat.XLSX.mimeType ->
                withStagedPackage(input, cacheDirectory, storageReserveBytes, isCancelled) { parts ->
                    val sheet = requireNotNull(parts["xl/worksheets/sheet1.xml"]) {
                        "The workbook has no first worksheet at the expected OOXML path."
                    }
                    val sharedStrings = parts["xl/sharedStrings.xml"]?.let { file ->
                        parseSharedStrings(FileInputStream(file), isCancelled)
                    }.orEmpty()
                    ImportedOfficeDocument(
                        title = title,
                        body = parseXlsxAsCsv(FileInputStream(sheet), sharedStrings, isCancelled),
                        suggestedFormat = OfficeArtifactFormat.XLSX
                    )
                }
            extension == "csv" || mime.contains("csv") ->
                ImportedOfficeDocument(
                    title,
                    decodeUtf8Bounded(input, isCancelled),
                    OfficeArtifactFormat.XLSX
                )
            extension == "txt" || mime == "text/plain" ->
                ImportedOfficeDocument(
                    title,
                    decodeUtf8Bounded(input, isCancelled),
                    OfficeArtifactFormat.DOCX
                )
            extension == "pdf" || mime == "application/pdf" ->
                throw UnsupportedOperationException(
                    "PDF import requires a registered on-device OCR/text extraction engine. PDF export is supported; PDF import is not enabled on this build."
                )
            else -> throw IllegalArgumentException("Supported imports are DOCX, XLSX, CSV and TXT.")
        }.also { imported ->
            require(imported.body.isNotBlank()) { "The imported document contains no readable text." }
            require(imported.body.length <= MAX_TEXT_BUFFER_CHARS) {
                "The extracted text exceeds the current editor's in-memory text budget. Use a file-backed document workflow."
            }
        }
    }

    private inline fun <T> withStagedPackage(
        input: InputStream,
        cacheDirectory: File,
        storageReserveBytes: Long,
        isCancelled: () -> Boolean,
        block: (Map<String, File>) -> T
    ): T {
        val tempDirectory = File(cacheDirectory, TEMP_DIRECTORY_PREFIX + UUID.randomUUID().toString())
        require(tempDirectory.mkdir()) { "Could not create a private Office import staging directory." }
        return try {
            val staged = stageSelectedZipParts(
                input = input,
                stagingDirectory = tempDirectory,
                wanted = setOf("word/document.xml", "xl/worksheets/sheet1.xml", "xl/sharedStrings.xml"),
                storageReserveBytes = storageReserveBytes,
                isCancelled = isCancelled
            )
            block(staged)
        } finally {
            tempDirectory.deleteRecursively()
        }
    }

    private fun stageSelectedZipParts(
        input: InputStream,
        stagingDirectory: File,
        wanted: Set<String>,
        storageReserveBytes: Long,
        isCancelled: () -> Boolean
    ): Map<String, File> {
        val staged = LinkedHashMap<String, File>()
        val seenEntries = HashSet<String>()
        val buffer = ByteArray(BUFFER_BYTES)
        var entryCount = 0

        ZipInputStream(input.buffered(BUFFER_BYTES), Charsets.UTF_8).use { zip ->
            while (true) {
                checkNotInterrupted(isCancelled)
                val entry = zip.nextEntry ?: break
                entryCount++
                require(entryCount <= MAX_ZIP_ENTRIES) {
                    "The Office archive contains too many ZIP entries."
                }
                val normalizedName = validateZipEntryName(entry.name)
                require(seenEntries.add(normalizedName)) {
                    "The Office archive contains a duplicate ZIP entry: $normalizedName"
                }

                val outputFile = if (normalizedName in wanted) {
                    val slot = staged.size
                    require(slot < MAX_STAGED_PARTS) {
                        "The Office package contains more selected XML parts than this importer supports."
                    }
                    File(stagingDirectory, "part-$slot.xml").also { staged[normalizedName] = it }
                } else null

                if (outputFile == null) {
                    while (true) {
                        checkNotInterrupted(isCancelled)
                        val count = zip.read(buffer)
                        if (count < 0) break
                    }
                } else {
                    FileOutputStream(outputFile, false).buffered(BUFFER_BYTES).use { output ->
                        while (true) {
                            checkNotInterrupted(isCancelled)
                            val count = zip.read(buffer)
                            if (count < 0) break
                            require(stagingDirectory.usableSpace > storageReserveBytes + count) {
                                "Not enough free storage to safely stage the selected Office XML part."
                            }
                            output.write(buffer, 0, count)
                        }
                        output.flush()
                    }
                }
                zip.closeEntry()
            }
        }
        return staged
    }

    private fun validateZipEntryName(name: String): String {
        require(name.isNotBlank() && name.length <= 1_024) {
            "The Office archive contains an invalid ZIP entry name."
        }
        require('\u0000' !in name && '\\' !in name && !name.startsWith("/") && !name.startsWith("\\") &&
            !Regex("^[A-Za-z]:").containsMatchIn(name)) {
            "The Office archive contains an unsafe ZIP entry path."
        }
        val segments = name.split('/')
        require(segments.none { it == ".." || it == "." }) {
            "The Office archive contains a path-traversal ZIP entry."
        }
        return name
    }

    private fun parseDocx(input: InputStream, isCancelled: () -> Boolean): String {
        input.use { source ->
            val parser = secureParser(source)
            val output = StringBuilder()
            var inText = false
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                checkNotInterrupted(isCancelled)
                when (event) {
                    XmlPullParser.START_TAG -> when (parser.name) {
                        "t" -> inText = true
                        "tab" -> appendBounded(output, "\\t")
                        "br", "cr" -> appendBounded(output, "\\n")
                    }
                    XmlPullParser.TEXT, XmlPullParser.CDSECT -> if (inText) {
                        appendBounded(output, parser.text.orEmpty())
                    }
                    XmlPullParser.END_TAG -> when (parser.name) {
                        "t" -> inText = false
                        "p" -> appendBounded(output, "\\n")
                    }
                }
                event = parser.next()
            }
            return output.toString().trim()
        }
    }

    private fun parseXlsxAsCsv(
        input: InputStream,
        sharedStrings: List<String>,
        isCancelled: () -> Boolean
    ): String {
        input.use { source ->
            val parser = secureParser(source)
            val output = StringBuilder()
            var currentRow: MutableMap<Int, String>? = null
            var currentColumn = 0
            var cellType = ""
            var inValue = false
            var inFormula = false
            var inInlineText = false
            var value = StringBuilder()
            var formula = StringBuilder()
            var inlineText = StringBuilder()
            var rowCount = 0
            var event = parser.eventType

            while (event != XmlPullParser.END_DOCUMENT) {
                checkNotInterrupted(isCancelled)
                when (event) {
                    XmlPullParser.START_TAG -> when (parser.name) {
                        "row" -> currentRow = sortedMapOf()
                        "c" -> {
                            val reference = parser.getAttributeValue(null, "r").orEmpty()
                            currentColumn = reference.takeWhile { it.isLetter() }.let { letters ->
                                if (letters.isBlank()) -1 else columnIndex(letters)
                            }
                            cellType = parser.getAttributeValue(null, "t").orEmpty()
                            value = StringBuilder()
                            formula = StringBuilder()
                            inlineText = StringBuilder()
                        }
                        "v" -> inValue = true
                        "f" -> inFormula = true
                        "t" -> if (cellType == "inlineStr") inInlineText = true
                    }
                    XmlPullParser.TEXT, XmlPullParser.CDSECT -> {
                        val text = parser.text.orEmpty()
                        when {
                            inFormula -> appendBounded(formula, text, OfficeArtifactEngine.MAX_CELL_CHARS)
                            inInlineText -> appendBounded(inlineText, text, OfficeArtifactEngine.MAX_CELL_CHARS)
                            inValue -> appendBounded(value, text, OfficeArtifactEngine.MAX_CELL_CHARS)
                        }
                    }
                    XmlPullParser.END_TAG -> when (parser.name) {
                        "v" -> inValue = false
                        "f" -> inFormula = false
                        "t" -> inInlineText = false
                        "c" -> {
                            val cellValue = when {
                                formula.isNotEmpty() -> "=" + formula
                                cellType == "s" -> {
                                    val index = value.toString().toIntOrNull()
                                        ?: throw IllegalArgumentException("Worksheet shared-string index is invalid.")
                                    sharedStrings.getOrNull(index)
                                        ?: throw IllegalArgumentException("Worksheet shared-string index is outside the shared string table.")
                                }
                                cellType == "inlineStr" -> inlineText.toString()
                                else -> value.toString()
                            }
                            require(cellValue.length <= OfficeArtifactEngine.MAX_CELL_CHARS) {
                                "An imported spreadsheet cell exceeds the current cell-text budget."
                            }
                            if (currentColumn >= 0) currentRow?.set(currentColumn, cellValue)
                        }
                        "row" -> {
                            rowCount++
                            require(rowCount <= OfficeArtifactEngine.MAX_SPREADSHEET_ROWS) {
                                "Imported worksheet exceeds the current 10,000-row editor budget."
                            }
                            val row = currentRow.orEmpty()
                            val columnCount = (row.keys.maxOrNull() ?: -1) + 1
                            require(columnCount <= OfficeArtifactEngine.MAX_SPREADSHEET_COLUMNS) {
                                "Imported worksheet exceeds the current 200-column editor budget."
                            }
                            if (output.isNotEmpty()) appendBounded(output, "\\n")
                            appendBounded(
                                output,
                                (0 until columnCount).joinToString(",") { index -> csvEscape(row[index].orEmpty()) }
                            )
                            currentRow = null
                        }
                    }
                }
                event = parser.next()
            }
            require(rowCount > 0 && output.isNotBlank()) { "The workbook's first worksheet is empty." }
            return output.toString()
        }
    }

    private fun parseSharedStrings(input: InputStream, isCancelled: () -> Boolean): List<String> {
        input.use { source ->
            val parser = secureParser(source)
            val results = mutableListOf<String>()
            var inItem = false
            var inText = false
            var value = StringBuilder()
            var totalChars = 0
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                checkNotInterrupted(isCancelled)
                when (event) {
                    XmlPullParser.START_TAG -> when (parser.name) {
                        "si" -> {
                            inItem = true
                            value = StringBuilder()
                        }
                        "t" -> if (inItem) inText = true
                    }
                    XmlPullParser.TEXT, XmlPullParser.CDSECT -> if (inItem && inText) {
                        appendBounded(value, parser.text.orEmpty(), OfficeArtifactEngine.MAX_CELL_CHARS)
                    }
                    XmlPullParser.END_TAG -> when (parser.name) {
                        "t" -> inText = false
                        "si" -> if (inItem) {
                            totalChars += value.length
                            require(totalChars <= MAX_SHARED_STRING_CHARS) {
                                "The workbook shared-string table exceeds the current editor text budget."
                            }
                            results += value.toString()
                            inItem = false
                        }
                    }
                }
                event = parser.next()
            }
            return results
        }
    }

    private fun secureParser(input: InputStream): XmlPullParser =
        Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            setInput(input, Charsets.UTF_8.name())
        }

    private fun appendBounded(
        output: StringBuilder,
        value: String,
        maximum: Int = MAX_TEXT_BUFFER_CHARS
    ) {
        require(output.length.toLong() + value.length.toLong() <= maximum.toLong()) {
            "Extracted document text exceeds the current editor's in-memory budget. Use a file-backed document workflow."
        }
        output.append(value)
    }

    private fun decodeUtf8Bounded(input: InputStream, isCancelled: () -> Boolean): String {
        val output = StringBuilder()
        InputStreamReader(input, StandardCharsets.UTF_8).use { reader ->
            val buffer = CharArray(8 * 1024)
            while (true) {
                checkNotInterrupted(isCancelled)
                val count = reader.read(buffer)
                if (count < 0) break
                appendBounded(output, String(buffer, 0, count))
            }
        }
        return output.toString().removePrefix("\uFEFF")
    }

    private fun checkNotInterrupted(isCancelled: () -> Boolean) {
        if (Thread.currentThread().isInterrupted || isCancelled()) {
            throw InterruptedIOException("Office import was cancelled.")
        }
    }

    private fun columnIndex(letters: String): Int {
        if (letters.isBlank()) return -1
        var value = 0
        letters.uppercase().forEach { char ->
            require(char in 'A'..'Z') { "Worksheet cell reference is invalid." }
            value = value * 26 + (char - 'A' + 1)
        }
        return value.coerceAtMost(OfficeArtifactEngine.MAX_SPREADSHEET_COLUMNS + 1) - 1
    }

    private fun csvEscape(value: String): String {
        if (value.any { it == ',' || it == '"' || it == '\\n' || it == '\\r' }) {
            return "\"" + value.replace("\"", "\"\"") + "\""
        }
        return value
    }
}
