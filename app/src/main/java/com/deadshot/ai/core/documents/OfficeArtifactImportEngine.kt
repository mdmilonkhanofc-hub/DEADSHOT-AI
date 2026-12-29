package com.deadshot.ai.core.documents

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.StringReader
import java.util.zip.ZipInputStream

data class ImportedOfficeDocument(
    val title: String,
    val body: String,
    val suggestedFormat: OfficeArtifactFormat
)

/**
 * Bounded, read-only Office Open XML importer.
 * Formulas are imported as literal text and are never evaluated.
 */
object OfficeArtifactImportEngine {
    const val MAX_INPUT_BYTES = 12 * 1024 * 1024
    const val MAX_UNCOMPRESSED_BYTES = 10 * 1024 * 1024
    const val MAX_ZIP_ENTRIES = 1_024

    fun importBytes(
        bytes: ByteArray,
        mimeType: String?,
        fileName: String
    ): ImportedOfficeDocument {
        require(bytes.isNotEmpty() && bytes.size <= MAX_INPUT_BYTES) {
            "The selected document is empty or exceeds the 12 MB import limit."
        }
        val extension = fileName.substringAfterLast('.', "").lowercase()
        val mime = mimeType.orEmpty().lowercase()
        val title = fileName.substringBeforeLast('.', fileName)
            .replace(Regex("\\s+"), " ")
            .take(180)
            .ifBlank { "Imported document" }

        return when {
            extension == "docx" || mime == OfficeArtifactFormat.DOCX.mimeType ->
                ImportedOfficeDocument(
                    title,
                    importDocx(bytes),
                    OfficeArtifactFormat.DOCX
                )
            extension == "xlsx" || mime == OfficeArtifactFormat.XLSX.mimeType ->
                ImportedOfficeDocument(
                    title,
                    importXlsxAsCsv(bytes),
                    OfficeArtifactFormat.XLSX
                )
            extension == "csv" || mime.contains("csv") || mime == "text/plain" ->
                ImportedOfficeDocument(
                    title,
                    decodeUtf8(bytes),
                    if (extension == "csv" || mime.contains("csv")) OfficeArtifactFormat.XLSX
                    else OfficeArtifactFormat.DOCX
                )
            extension == "txt" ->
                ImportedOfficeDocument(title, decodeUtf8(bytes), OfficeArtifactFormat.DOCX)
            extension == "pdf" || mime == "application/pdf" ->
                throw UnsupportedOperationException(
                    "PDF import requires the on-device OCR/text extraction engine. PDF export is supported; PDF import is not enabled on this build."
                )
            else -> throw IllegalArgumentException("Supported imports are DOCX, XLSX, CSV and TXT.")
        }.also { imported ->
            require(imported.body.isNotBlank()) { "The imported document contains no readable text." }
            require(imported.body.length <= OfficeArtifactEngine.MAX_SPREADSHEET_CSV_CHARS) {
                "Imported document text exceeds the editor size limit."
            }
        }
    }

    private fun importDocx(bytes: ByteArray): String {
        val xml = readSelectedZipEntries(bytes, setOf("word/document.xml"))
            .getValue("word/document.xml")
        val parser = secureParser(xml)
        val output = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "t" -> output.append(parser.nextText())
                    "tab" -> output.append('\t')
                    "br", "cr" -> output.append('\n')
                }
                XmlPullParser.END_TAG -> if (parser.name == "p") output.append('\n')
            }
            event = parser.next()
        }
        return output.toString().trim()
    }

    private fun importXlsxAsCsv(bytes: ByteArray): String {
        val entries = readSelectedZipEntries(
            bytes,
            setOf("xl/worksheets/sheet1.xml", "xl/sharedStrings.xml")
        )
        val sheet = entries["xl/worksheets/sheet1.xml"]
            ?: throw IllegalArgumentException("The workbook has no first worksheet at the expected OOXML path.")
        val shared = entries["xl/sharedStrings.xml"]?.let(::parseSharedStrings).orEmpty()
        val parser = secureParser(sheet)
        val rows = mutableListOf<List<String>>()
        var currentRow: MutableMap<Int, String>? = null
        var currentColumn = 0
        var cellType = ""
        var value = ""
        var inlineText = StringBuilder()
        var formula = ""
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "row" -> currentRow = sortedMapOf()
                    "c" -> {
                        val reference = parser.getAttributeValue(null, "r").orEmpty()
                        currentColumn = reference.takeWhile { it.isLetter() }.let(::columnIndex)
                        cellType = parser.getAttributeValue(null, "t").orEmpty()
                        value = ""
                        formula = ""
                        inlineText = StringBuilder()
                    }
                    "v" -> value = parser.nextText()
                    "f" -> formula = parser.nextText()
                    "t" -> {
                        if (cellType == "inlineStr") inlineText.append(parser.nextText())
                    }
                }
                XmlPullParser.END_TAG -> when (parser.name) {
                    "c" -> {
                        val cellValue = when {
                            formula.isNotBlank() -> "=" + formula
                            cellType == "s" -> {
                                val index = value.toIntOrNull()
                                    ?: throw IllegalArgumentException("Worksheet shared-string index is invalid.")
                                shared.getOrNull(index)
                                    ?: throw IllegalArgumentException("Worksheet shared-string index is outside the shared string table.")
                            }
                            cellType == "inlineStr" -> inlineText.toString()
                            else -> value
                        }
                        require(cellValue.length <= OfficeArtifactEngine.MAX_CELL_CHARS) {
                            "An imported spreadsheet cell exceeds the text limit."
                        }
                        if (currentColumn > 0) currentRow?.set(currentColumn - 1, cellValue)
                    }
                    "row" -> {
                        val row = currentRow.orEmpty()
                        val columnCount = (row.keys.maxOrNull() ?: -1) + 1
                        require(columnCount <= OfficeArtifactEngine.MAX_SPREADSHEET_COLUMNS) {
                            "Imported worksheet exceeds 200 columns."
                        }
                        rows += (0 until columnCount).map { row[it].orEmpty() }
                        require(rows.size <= OfficeArtifactEngine.MAX_SPREADSHEET_ROWS) {
                            "Imported worksheet exceeds 10,000 rows."
                        }
                        currentRow = null
                    }
                }
            }
            event = parser.next()
        }
        require(rows.isNotEmpty()) { "The workbook's first worksheet is empty." }
        val csv = rows.joinToString("\n") { row -> row.joinToString(",")(::csvEscape) }
        require(csv.length <= OfficeArtifactEngine.MAX_SPREADSHEET_CSV_CHARS) {
            "Imported spreadsheet exceeds the editor size limit."
        }
        return csv
    }

    private fun parseSharedStrings(xml: String): List<String> {
        val parser = secureParser(xml)
        val results = mutableListOf<String>()
        var inItem = false
        var value = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "si" -> {
                        inItem = true
                        value = StringBuilder()
                    }
                    "t" -> if (inItem) value.append(parser.nextText())
                }
                XmlPullParser.END_TAG -> if (parser.name == "si" && inItem) {
                    results += value.toString()
                    inItem = false
                    require(results.size <= OfficeArtifactEngine.MAX_SPREADSHEET_ROWS * 200) {
                        "Shared string table is too large."
                    }
                }
            }
            event = parser.next()
        }
        return results
    }

    private fun secureParser(xml: String): XmlPullParser =
        Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
            setFeature(XmlPullParser.FEATURE_VALIDATION, false)
            setInput(StringReader(xml))
        }

    private fun readSelectedZipEntries(bytes: ByteArray, wanted: Set<String>): Map<String, String> {
        val result = mutableMapOf<String, String>()
        var total = 0
        var count = 0
        ZipInputStream(ByteArrayInputStream(bytes), Charsets.UTF_8).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                count++
                require(count <= MAX_ZIP_ENTRIES) { "Office package contains too many ZIP entries." }
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8 * 1024)
                while (true) {
                    val read = zip.read(buffer)
                    if (read < 0) break
                    total += read
                    require(total <= MAX_UNCOMPRESSED_BYTES) {
                        "Office package expands beyond the 10 MB import safety limit."
                    }
                    if (entry.name in wanted) output.write(buffer, 0, read)
                }
                if (entry.name in wanted) {
                    result[entry.name] = String(output.toByteArray(), Charsets.UTF_8)
                }
                zip.closeEntry()
            }
        }
        return result
    }

    private fun columnIndex(letters: String): Int {
        if (letters.isBlank()) return 1
        var value = 0
        letters.uppercase().forEach { char ->
            require(char in 'A'..'Z') { "Worksheet cell reference is invalid." }
            value = value * 26 + (char - 'A' + 1)
        }
        return value.coerceIn(1, OfficeArtifactEngine.MAX_SPREADSHEET_COLUMNS + 1)
    }

    private fun csvEscape(value: String): String {
        if (value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            return "\"" + value.replace("\"", "\"\"") + "\""
        }
        return value
    }

    private fun decodeUtf8(bytes: ByteArray): String =
        String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")
}
