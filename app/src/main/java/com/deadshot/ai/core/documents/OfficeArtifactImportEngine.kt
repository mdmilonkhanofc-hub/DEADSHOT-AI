package com.deadshot.ai.core.documents

import org.xml.sax.Attributes
import org.xml.sax.EntityResolver
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler
import org.xml.sax.ext.DefaultHandler2
import javax.xml.XMLConstants
import javax.xml.parsers.SAXParserFactory
import java.io.StringReader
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
 * evaluated. This engine handles OOXML, CSV, TXT and Markdown; the Chat attachment
 * pipeline routes PDF files to the separate on-device PdfAttachmentTextExtractor.
 */
object OfficeArtifactImportEngine {
    const val MAX_ZIP_ENTRIES = 1_024
    const val MAX_WORKSHEETS = 128
    const val MAX_STAGED_PARTS = MAX_WORKSHEETS + 3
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
            extension == "pptx" || mime == OfficeArtifactFormat.PPTX.mimeType ->
                withStagedPptxSlides(input, cacheDirectory, storageReserveBytes, isCancelled) { slides ->
                    val output = StringBuilder()
                    slides.forEach { (slideNumber, slideFile) ->
                        checkNotInterrupted(isCancelled)
                        val remainingChars = (MAX_TEXT_BUFFER_CHARS - output.length).coerceAtLeast(0)
                        val slideText = FileInputStream(slideFile).use { slideInput ->
                            parseDocx(slideInput, isCancelled, remainingChars)
                        }
                        if (slideText.isNotBlank()) {
                            val prefix = if (output.isEmpty()) "" else "\n\n"
                            appendBounded(
                                output,
                                prefix + "SLIDE $slideNumber\n" + slideText,
                                MAX_TEXT_BUFFER_CHARS
                            )
                        }
                    }
                    require(output.isNotBlank()) { "The presentation contains no readable slide text." }
                    ImportedOfficeDocument(title, output.toString(), OfficeArtifactFormat.PPTX)
                }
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
                withStagedPackage(
                    input,
                    cacheDirectory,
                    storageReserveBytes,
                    isCancelled,
                    includeWorksheetParts = true
                ) { parts ->
                    val workbook = requireNotNull(parts["xl/workbook.xml"]) {
                        "The workbook is missing xl/workbook.xml."
                    }
                    val relationshipsFile = requireNotNull(parts["xl/_rels/workbook.xml.rels"]) {
                        "The workbook is missing xl/_rels/workbook.xml.rels."
                    }
                    val sheets = FileInputStream(workbook).use { parseXlsxWorkbookSheets(it, isCancelled) }
                    val relationships = FileInputStream(relationshipsFile).use {
                        parseXlsxWorkbookRelationships(it, isCancelled)
                    }
                    val worksheetFiles = sheets.mapNotNull { sheet ->
                        val relationship = requireNotNull(relationships[sheet.relationshipId]) {
                            "Worksheet '${sheet.name}' references an unknown workbook relationship."
                        }
                        if (!relationship.type.endsWith("/worksheet", ignoreCase = true)) {
                            null
                        } else {
                            require(!relationship.external) {
                                "External workbook worksheet relationships are not allowed."
                            }
                            val partPath = resolveXlsxWorksheetTarget(relationship.target)
                            val file = requireNotNull(parts[partPath]) {
                                "Workbook worksheet '${sheet.name}' references a missing XML part."
                            }
                            sheet.name to file
                        }
                    }
                    require(worksheetFiles.isNotEmpty()) {
                        "The workbook has no supported worksheet XML parts."
                    }
                    require(worksheetFiles.size <= MAX_WORKSHEETS) {
                        "The workbook exceeds the supported $MAX_WORKSHEETS worksheet budget."
                    }
                    val sharedStrings = parts["xl/sharedStrings.xml"]?.let { file ->
                        parseSharedStrings(FileInputStream(file), isCancelled)
                    }.orEmpty()
                    val output = StringBuilder()
                    worksheetFiles.forEach { (sheetName, sheetFile) ->
                        checkNotInterrupted(isCancelled)
                        val remainingChars = (MAX_TEXT_BUFFER_CHARS - output.length).coerceAtLeast(0)
                        require(remainingChars > 0) {
                            "Imported workbook exceeds the current editor text budget."
                        }
                        val sheetText = FileInputStream(sheetFile).use { sheetInput ->
                            parseXlsxAsCsv(
                                sheetInput,
                                sharedStrings,
                                isCancelled,
                                maximumChars = remainingChars
                            )
                        }
                        // Empty sheets are legal OOXML. Preserve populated sheets and
                        // let the workbook-level non-empty check reject all-empty files.
                        if (sheetText.isNotBlank()) {
                            if (output.isNotEmpty()) appendBounded(output, "\n\n")
                            val safeName = sheetName
                                .replace(Regex("[\\r\\n\\u0000-\\u001f]"), " ")
                                .trim()
                                .take(31)
                                .ifBlank { "Worksheet" }
                            appendBounded(output, "SHEET $safeName\n")
                            appendBounded(output, sheetText)
                        }
                    }
                    ImportedOfficeDocument(
                        title = title,
                        body = output.toString(),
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
            extension == "md" || mime == "text/markdown" || mime == "text/x-markdown" ->
                ImportedOfficeDocument(
                    title,
                    decodeUtf8Bounded(input, isCancelled),
                    OfficeArtifactFormat.DOCX
                )
            extension == "pdf" || mime == "application/pdf" ->
                throw UnsupportedOperationException(
                    "PDF import requires a registered on-device OCR/text extraction engine. PDF export is supported; PDF import is not enabled on this build."
                )
            else -> throw IllegalArgumentException("Supported Office-engine imports are DOCX, XLSX, PPTX, CSV, TXT and Markdown. PDF uses the dedicated on-device attachment extractor.")
        }.also { imported ->
            require(imported.body.isNotBlank()) { "The imported document contains no readable text." }
            require(imported.body.length <= MAX_TEXT_BUFFER_CHARS) {
                "The extracted text exceeds the current editor's in-memory text budget. Use a file-backed document workflow."
            }
        }
    }

    /**
     * Stage only slide XML parts from a PPTX package. Slide files are processed in numeric
     * order even when ZIP directory order differs. Every archive entry is still validated
     * and consumed so duplicate/path-traversal entries cannot hide in ignored parts.
     */
    private fun <T> withStagedPptxSlides(
        input: InputStream,
        cacheDirectory: File,
        storageReserveBytes: Long,
        isCancelled: () -> Boolean,
        block: (List<Pair<Int, File>>) -> T
    ): T {
        val tempDirectory = File(cacheDirectory, TEMP_DIRECTORY_PREFIX + UUID.randomUUID())
        require(tempDirectory.mkdir()) { "Could not create a private presentation staging directory." }
        return try {
            val slides = sortedMapOf<Int, File>()
            val seenEntries = HashSet<String>()
            val buffer = ByteArray(BUFFER_BYTES)
            val expandedByteBudget = (tempDirectory.usableSpace - storageReserveBytes).coerceAtLeast(0L)
            var expandedBytes = 0L
            var entryCount = 0

            ZipInputStream(input.buffered(BUFFER_BYTES), Charsets.UTF_8).use { zip ->
                while (true) {
                    checkNotInterrupted(isCancelled)
                    val entry = zip.nextEntry ?: break
                    entryCount++
                    require(entryCount <= MAX_ZIP_ENTRIES) {
                        "The presentation archive contains too many ZIP entries."
                    }
                    val name = validateZipEntryName(entry.name)
                    require(seenEntries.add(name)) {
                        "The presentation archive contains a duplicate ZIP entry: $name"
                    }

                    val slideNumber = PPTX_SLIDE_ENTRY.matchEntire(name)
                        ?.groupValues?.getOrNull(1)?.toIntOrNull()
                    val outputFile = if (slideNumber != null) {
                        require(!slides.containsKey(slideNumber)) {
                            "The presentation contains a duplicate slide number."
                        }
                        File(tempDirectory, "slide-$slideNumber.xml").also {
                            slides[slideNumber] = it
                        }
                    } else null

                    if (outputFile == null) {
                        while (true) {
                            checkNotInterrupted(isCancelled)
                            val count = zip.read(buffer)
                            if (count < 0) break
                            require(count.toLong() <= expandedByteBudget - expandedBytes) {
                                "Presentation decompression exceeded currently available safe storage budget."
                            }
                            expandedBytes += count
                        }
                    } else {
                        FileOutputStream(outputFile, false).buffered(BUFFER_BYTES).use { output ->
                            while (true) {
                                checkNotInterrupted(isCancelled)
                                val count = zip.read(buffer)
                                if (count < 0) break
                                require(count.toLong() <= expandedByteBudget - expandedBytes) {
                                    "Presentation decompression exceeded currently available safe storage budget."
                                }
                                expandedBytes += count
                                require(tempDirectory.usableSpace > storageReserveBytes + count) {
                                    "Not enough free storage to safely stage presentation slide XML."
                                }
                                output.write(buffer, 0, count)
                            }
                            output.flush()
                        }
                    }
                    zip.closeEntry()
                }
            }
            require(slides.isNotEmpty()) { "The PPTX package contains no readable slide XML parts." }
            block(slides.entries.map { it.key to it.value })
        } finally {
            tempDirectory.deleteRecursively()
        }
    }

    private val PPTX_SLIDE_ENTRY = Regex("^ppt/slides/slide([1-9][0-9]{0,5})\\.xml$")

    private fun <T> withStagedPackage(
        input: InputStream,
        cacheDirectory: File,
        storageReserveBytes: Long,
        isCancelled: () -> Boolean,
        includeWorksheetParts: Boolean = false,
        block: (Map<String, File>) -> T
    ): T {
        val tempDirectory = File(cacheDirectory, TEMP_DIRECTORY_PREFIX + UUID.randomUUID().toString())
        require(tempDirectory.mkdir()) { "Could not create a private Office import staging directory." }
        return try {
            val staged = stageSelectedZipParts(
                input = input,
                stagingDirectory = tempDirectory,
                wanted = buildSet {
                    add("word/document.xml")
                    add("xl/sharedStrings.xml")
                    if (includeWorksheetParts) {
                        add("xl/workbook.xml")
                        add("xl/_rels/workbook.xml.rels")
                    }
                },
                storageReserveBytes = storageReserveBytes,
                isCancelled = isCancelled,
                includeWorksheetParts = includeWorksheetParts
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
        isCancelled: () -> Boolean,
        includeWorksheetParts: Boolean = false
    ): Map<String, File> {
        val staged = LinkedHashMap<String, File>()
        val seenEntries = HashSet<String>()
        val buffer = ByteArray(BUFFER_BYTES)
        val expandedByteBudget = (stagingDirectory.usableSpace - storageReserveBytes).coerceAtLeast(0L)
        var expandedBytes = 0L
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

                val includeWorksheet = includeWorksheetParts && WORKSHEET_ENTRY.matches(normalizedName)
                val outputFile = if (normalizedName in wanted || includeWorksheet) {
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
                        require(count.toLong() <= expandedByteBudget - expandedBytes) {
                            "Office archive decompression exceeded currently available safe storage budget."
                        }
                        expandedBytes += count
                    }
                } else {
                    FileOutputStream(outputFile, false).buffered(BUFFER_BYTES).use { output ->
                        while (true) {
                            checkNotInterrupted(isCancelled)
                            val count = zip.read(buffer)
                            if (count < 0) break
                            require(count.toLong() <= expandedByteBudget - expandedBytes) {
                                "Office archive decompression exceeded currently available safe storage budget."
                            }
                            expandedBytes += count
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

    private fun parseDocx(
        input: InputStream,
        isCancelled: () -> Boolean,
        maximumChars: Int = MAX_TEXT_BUFFER_CHARS
    ): String {
        val output = StringBuilder()
        val handler = object : DefaultHandler() {
            private var captureText = false

            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
                checkSaxCancelled(isCancelled)
                when (xmlLocalName(localName, qName)) {
                    "t" -> captureText = true
                    "tab" -> appendBounded(output, "\t", maximumChars)
                    "br", "cr" -> appendBounded(output, "\n", maximumChars)
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                checkSaxCancelled(isCancelled)
                if (captureText && length > 0) {
                    appendBounded(output, String(ch, start, length), maximumChars)
                }
            }

            override fun endElement(uri: String?, localName: String?, qName: String?) {
                checkSaxCancelled(isCancelled)
                when (xmlLocalName(localName, qName)) {
                    "t" -> captureText = false
                    "p" -> appendBounded(output, "\n", maximumChars)
                }
            }
        }
        parseSecureXml(input, handler)
        return output.toString().trim()
    }

    private val WORKSHEET_ENTRY = Regex("^xl/worksheets/sheet[1-9][0-9]{0,5}\\.xml$")
    private data class XlsxSheetReference(val name: String, val relationshipId: String)
    private data class XlsxWorksheetRelationship(
        val type: String,
        val target: String,
        val external: Boolean
    )

    private fun parseXlsxWorkbookSheets(
        input: InputStream,
        isCancelled: () -> Boolean
    ): List<XlsxSheetReference> {
        val sheets = mutableListOf<XlsxSheetReference>()
        val handler = object : DefaultHandler() {
            override fun startElement(
                uri: String?,
                localName: String?,
                qName: String?,
                attributes: Attributes?
            ) {
                checkSaxCancelled(isCancelled)
                if (xmlLocalName(localName, qName) != "sheet") return
                val name = attributes?.getValue("name").orEmpty().trim()
                val relationshipId = attributes?.getValue(
                    "http://schemas.openxmlformats.org/officeDocument/2006/relationships",
                    "id"
                ) ?: attributes?.getValue("r:id").orEmpty()
                require(name.isNotBlank() && relationshipId.isNotBlank()) {
                    "The workbook contains a worksheet without a name or relationship ID."
                }
                sheets += XlsxSheetReference(name, relationshipId)
                require(sheets.size <= MAX_WORKSHEETS) {
                    "The workbook exceeds the supported $MAX_WORKSHEETS worksheet budget."
                }
            }
        }
        parseSecureXml(input, handler)
        require(sheets.isNotEmpty()) { "The workbook contains no worksheet declarations." }
        return sheets
    }

    private fun parseXlsxWorkbookRelationships(
        input: InputStream,
        isCancelled: () -> Boolean
    ): Map<String, XlsxWorksheetRelationship> {
        val relationships = LinkedHashMap<String, XlsxWorksheetRelationship>()
        val handler = object : DefaultHandler() {
            override fun startElement(
                uri: String?,
                localName: String?,
                qName: String?,
                attributes: Attributes?
            ) {
                checkSaxCancelled(isCancelled)
                if (xmlLocalName(localName, qName) != "Relationship") return
                val id = attributes?.getValue("Id").orEmpty().trim()
                val type = attributes?.getValue("Type").orEmpty().trim()
                val target = attributes?.getValue("Target").orEmpty().trim()
                val targetMode = attributes?.getValue("TargetMode").orEmpty()
                require(id.isNotBlank() && type.isNotBlank() && target.isNotBlank()) {
                    "The workbook contains an incomplete relationship."
                }
                require(!relationships.containsKey(id)) {
                    "The workbook contains a duplicate relationship ID."
                }
                relationships[id] = XlsxWorksheetRelationship(
                    type = type,
                    target = target,
                    external = targetMode.equals("External", ignoreCase = true)
                )
            }
        }
        parseSecureXml(input, handler)
        return relationships
    }

    /** Resolve only package-local worksheet targets; external or traversal targets fail closed. */
    private fun resolveXlsxWorksheetTarget(rawTarget: String): String {
        val target = rawTarget.trim()
        require(
            target.isNotBlank() &&
                !target.contains('\\') &&
                !target.contains('?') &&
                !target.contains('#') &&
                !Regex("^[A-Za-z][A-Za-z0-9+.-]*:").containsMatchIn(target)
        ) {
            "The workbook contains an invalid worksheet relationship target."
        }
        val packagePath = target.removePrefix("/")
        val segments = packagePath.split('/')
        require(segments.none { it.isBlank() || it == "." || it == ".." }) {
            "The workbook worksheet relationship escapes its OOXML package path."
        }
        val resolved = if (packagePath.startsWith("xl/")) packagePath else "xl/$packagePath"
        require(WORKSHEET_ENTRY.matches(resolved)) {
            "The workbook relationship does not resolve to a supported worksheet part."
        }
        return resolved
    }

    private fun parseXlsxAsCsv(
        input: InputStream,
        sharedStrings: List<String>,
        isCancelled: () -> Boolean,
        maximumChars: Int = MAX_TEXT_BUFFER_CHARS
    ): String {
        val output = StringBuilder()
        val handler = object : DefaultHandler() {
            private var currentRow: MutableMap<Int, String>? = null
            private var currentColumn = -1
            private var cellType = ""
            private var inValue = false
            private var inFormula = false
            private var inInlineText = false
            private var value = StringBuilder()
            private var formula = StringBuilder()
            private var inlineText = StringBuilder()
            private var rowCount = 0

            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
                checkSaxCancelled(isCancelled)
                when (xmlLocalName(localName, qName)) {
                    "row" -> currentRow = sortedMapOf()
                    "c" -> {
                        val reference = attributes?.getValue("r").orEmpty()
                        val columnLetters = reference.takeWhile { it.isLetter() }
                        currentColumn = if (columnLetters.isBlank()) -1 else columnIndex(columnLetters)
                        cellType = attributes?.getValue("t").orEmpty()
                        value = StringBuilder()
                        formula = StringBuilder()
                        inlineText = StringBuilder()
                    }
                    "v" -> inValue = true
                    "f" -> inFormula = true
                    "t" -> if (cellType == "inlineStr") inInlineText = true
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                checkSaxCancelled(isCancelled)
                if (length <= 0) return
                val text = String(ch, start, length)
                when {
                    inFormula -> appendBounded(formula, text, OfficeArtifactEngine.MAX_CELL_CHARS)
                    inInlineText -> appendBounded(inlineText, text, OfficeArtifactEngine.MAX_CELL_CHARS)
                    inValue -> appendBounded(value, text, OfficeArtifactEngine.MAX_CELL_CHARS)
                }
            }

            override fun endElement(uri: String?, localName: String?, qName: String?) {
                checkSaxCancelled(isCancelled)
                when (xmlLocalName(localName, qName)) {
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
                        if (output.isNotEmpty()) appendBounded(output, "\n", maximumChars)
                        appendBounded(
                            output,
                            (0 until columnCount).joinToString(",") { index -> csvEscape(row[index].orEmpty()) },
                            maximumChars
                        )
                        currentRow = null
                    }
                }
            }

        }
        parseSecureXml(input, handler)
        // Empty worksheets are valid OOXML parts; the workbook-level check rejects
        // a workbook only when all worksheet content is empty.
        return output.toString()
    }

    private fun parseSharedStrings(input: InputStream, isCancelled: () -> Boolean): List<String> {
        val results = mutableListOf<String>()
        val handler = object : DefaultHandler() {
            private var inItem = false
            private var inText = false
            private var value = StringBuilder()
            private var totalChars = 0

            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
                checkSaxCancelled(isCancelled)
                when (xmlLocalName(localName, qName)) {
                    "si" -> {
                        inItem = true
                        value = StringBuilder()
                    }
                    "t" -> if (inItem) inText = true
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                checkSaxCancelled(isCancelled)
                if (inItem && inText && length > 0) {
                    appendBounded(value, String(ch, start, length), OfficeArtifactEngine.MAX_CELL_CHARS)
                }
            }

            override fun endElement(uri: String?, localName: String?, qName: String?) {
                checkSaxCancelled(isCancelled)
                when (xmlLocalName(localName, qName)) {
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
        }
        parseSecureXml(input, handler)
        return results
    }

    /**
     * Namespace-aware SAX parsing is streaming on Android and ordinary JVMs.
     * DTDs and all external entity resolution are disabled; the resolver also
     * returns an empty source as a second fail-closed boundary.
     */
    private fun parseSecureXml(input: InputStream, handler: DefaultHandler) {
        val factory = SAXParserFactory.newInstance().apply {
            isNamespaceAware = true
        }
        // Android API 30 uses Expat. Its SAX factory does not expose the generic
        // JAXP/Apache security feature switches supported by desktop Xerces.
        // On Android, reject DTDs via the supported SAX lexical-handler callback
        // and deny every external entity through EntityResolver. On JVMs, also
        // enable the standard fail-closed parser features.
        val androidExpat = factory.javaClass.name == "org.apache.harmony.xml.parsers.SAXParserFactoryImpl"
        if (!androidExpat) {
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false)
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
        }
        val reader = factory.newSAXParser().xmlReader
        reader.entityResolver = EntityResolver { _, _ ->
            InputSource(StringReader(""))
        }
        if (androidExpat) {
            reader.setProperty(
                "http://xml.org/sax/properties/lexical-handler",
                object : DefaultHandler2() {
                    override fun startDTD(name: String?, publicId: String?, systemId: String?) {
                        throw SAXException("DTD declarations are not permitted in imported Office documents.")
                    }
                }
            )
        }
        reader.contentHandler = handler
        reader.errorHandler = handler
        input.use { source ->
            reader.parse(InputSource(source))
        }
    }

    private fun xmlLocalName(localName: String?, qName: String?): String {
        val candidate = localName?.takeIf { it.isNotBlank() }
            ?: qName?.substringAfter(':').orEmpty()
        return candidate
    }

    private fun checkSaxCancelled(isCancelled: () -> Boolean) {
        try {
            checkNotInterrupted(isCancelled)
        } catch (cancelled: InterruptedIOException) {
            throw SAXException("Office import was cancelled.", cancelled)
        }
    }

    private fun appendBounded(
        output: StringBuilder,
        value: String,
        maximum: Int = MAX_TEXT_BUFFER_CHARS
    ) {
        require(output.length.toLong() + value.length.toLong() <= maximum.toLong()) {
            "Extracted text exceeds the current editor's memory budget. No text was silently truncated; this Document Studio editor cannot currently hold the entire extracted content."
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
        if (value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            return "\"" + value.replace("\"", "\"\"") + "\""
        }
        return value
    }
}
