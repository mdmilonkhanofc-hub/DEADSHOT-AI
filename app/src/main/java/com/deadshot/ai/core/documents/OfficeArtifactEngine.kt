package com.deadshot.ai.core.documents

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.text.LineBreaker
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class OfficeArtifactFormat(val extension: String, val mimeType: String) {
    PDF("pdf", "application/pdf"),
    DOCX("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
    XLSX("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
    PPTX("pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation")
}

object OfficeArtifactEngine {
    const val MAX_DOCUMENT_CHARS = 200_000
    const val MAX_SPREADSHEET_CSV_CHARS = 2_000_000
    const val MAX_SPREADSHEET_ROWS = 10_000
    const val MAX_SPREADSHEET_COLUMNS = 200
    const val MAX_CELL_CHARS = 32_000
    private const val PPTX_SLIDE_TEXT_CHARS = 2_400

    fun createPdfBytes(title: String, body: String): ByteArray {
        val safeTitle = normalizeTitle(title)
        val content = normalizeDocumentBody(body)
        val document = PdfDocument()
        val output = ByteArrayOutputStream()
        try {
            val pageWidth = 595
            val pageHeight = 842
            val left = 44f
            val top = 58f
            val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(30, 40, 52)
                textSize = 10.5f
                typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            }
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(16, 36, 56)
                textSize = 19f
                typeface = Typeface.create("sans-serif", Typeface.BOLD)
            }
            val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(60, 85, 108)
                textSize = 8.5f
            }
            val layout = StaticLayout.Builder
                .obtain(content, 0, content.length, bodyPaint, pageWidth - 88)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setIncludePad(false)
                .setBreakStrategy(LineBreaker.BREAK_STRATEGY_HIGH_QUALITY)
                .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NORMAL)
                .build()
            val lineHeight = (bodyPaint.fontMetricsInt.descent - bodyPaint.fontMetricsInt.ascent + 5).coerceAtLeast(14)
            var line = 0
            var pageNumber = 1
            do {
                val page = document.startPage(
                    PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
                )
                val canvas = page.canvas
                canvas.drawColor(Color.WHITE)
                canvas.drawText("DEADSHOT AI · DOCUMENT STUDIO", left, 28f, headerPaint)
                canvas.drawText(safeTitle.take(72), left, top, titlePaint)
                canvas.drawLine(left, top + 15f, pageWidth - left, top + 15f, Paint().apply {
                    color = Color.rgb(204, 216, 226)
                    strokeWidth = 0.8f
                })
                var y = top + 42f
                val linesPerPage = ((pageHeight - y - 48f) / lineHeight).toInt().coerceAtLeast(1)
                val endLine = (line + linesPerPage).coerceAtMost(layout.lineCount)
                while (line < endLine) {
                    val start = layout.getLineStart(line)
                    val end = layout.getLineEnd(line)
                    val text = content.substring(start, end).trimEnd('\r', '\n')
                    val baseline = layout.getLineBaseline(line) - layout.getLineTop(line)
                    if (text.isNotBlank()) canvas.drawText(text, left, y + baseline, bodyPaint)
                    y += lineHeight
                    line++
                }
                canvas.drawLine(left, pageHeight - 32f, pageWidth - left, pageHeight - 32f, Paint().apply {
                    color = Color.rgb(218, 225, 232)
                    strokeWidth = 0.6f
                })
                canvas.drawText("Created on device · Page $pageNumber", left, pageHeight - 18f, headerPaint)
                document.finishPage(page)
                pageNumber++
            } while (line < layout.lineCount)
            document.writeTo(output)
            return output.toByteArray()
        } finally {
            document.close()
            output.close()
        }
    }

    fun createDocxBytes(title: String, body: String): ByteArray {
        val safeTitle = normalizeTitle(title)
        val content = normalizeDocumentBody(body)
        val paragraphs = content.split('\n').joinToString("") { paragraph ->
            if (paragraph.isBlank()) "<w:p/>"
            else "<w:p><w:r><w:t xml:space=\"preserve\">${xmlEscape(paragraph)}</w:t></w:r></w:p>"
        }
        val documentXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>
<w:p><w:pPr><w:pStyle w:val="Title"/></w:pPr><w:r><w:t>${xmlEscape(safeTitle)}</w:t></w:r></w:p>
$paragraphs
<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1134" w:right="1134" w:bottom="1134" w:left="1134"/></w:sectPr>
</w:body></w:document>"""
        val styles = """<?xml version="1.0" encoding="UTF-8"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
<w:style w:type="paragraph" w:default="1" w:styleId="Normal"><w:name w:val="Normal"/><w:rPr><w:rFonts w:ascii="Aptos" w:hAnsi="Aptos"/><w:sz w:val="22"/></w:rPr></w:style>
<w:style w:type="paragraph" w:styleId="Title"><w:name w:val="Title"/><w:basedOn w:val="Normal"/><w:rPr><w:b/><w:color w:val="102438"/><w:sz w:val="36"/></w:rPr></w:style>
</w:styles>"""
        return zipXml(mapOf(
            "[Content_Types].xml" to """<?xml version="1.0" encoding="UTF-8"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/><Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/></Types>""",
            "_rels/.rels" to """<?xml version="1.0" encoding="UTF-8"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/></Relationships>""",
            "word/document.xml" to documentXml,
            "word/styles.xml" to styles,
            "word/_rels/document.xml.rels" to """<?xml version="1.0" encoding="UTF-8"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/></Relationships>"""
        ))
    }

    fun createXlsxBytes(title: String, csv: String): ByteArray {
        val safeTitle = normalizeTitle(title)
        require(csv.length <= MAX_SPREADSHEET_CSV_CHARS) { "CSV input is too large." }
        val rows = parseCsv(csv)
        require(rows.size <= MAX_SPREADSHEET_ROWS) { "Spreadsheet has too many rows." }
        val columns = rows.maxOfOrNull { it.size } ?: 0
        require(columns in 1..MAX_SPREADSHEET_COLUMNS) { "Spreadsheet must contain between 1 and 200 columns." }
        require(rows.flatten().all { it.length <= MAX_CELL_CHARS }) { "A spreadsheet cell is too long." }

        val sheetRows = rows.mapIndexed { rowIndex, row ->
            val rowNumber = rowIndex + 1
            row.mapIndexed { columnIndex, value ->
                val ref = columnName(columnIndex + 1) + rowNumber
                if (isSafeNumericCell(value)) {
                    """<c r="$ref"><v>${xmlEscape(value.trim())}</v></c>"""
                } else {
                    """<c r="$ref" t="inlineStr"><is><t xml:space="preserve">${xmlEscape(value)}</t></is></c>"""
                }
            }.joinToString("").let { """<row r="$rowNumber">$it</row>""" }
        }.joinToString("")
        val sheetName = normalizeSheetName(safeTitle)
        val worksheet = """<?xml version="1.0" encoding="UTF-8"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><dimension ref="A1:${columnName(columns)}${rows.size}"/><sheetViews><sheetView workbookViewId="0"/></sheetViews><sheetData>$sheetRows</sheetData></worksheet>"""
        val workbook = """<?xml version="1.0" encoding="UTF-8"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="${xmlEscape(sheetName)}" sheetId="1" r:id="rId1"/></sheets></workbook>"""
        val styles = """<?xml version="1.0" encoding="UTF-8"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><fonts count="1"><font><sz val="11"/><name val="Aptos"/></font></fonts><fills count="2"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill></fills><borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders><cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs><cellXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/></cellXfs><cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>"""
        val core = """<?xml version="1.0" encoding="UTF-8"?>
<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>${xmlEscape(safeTitle)}</dc:title></cp:coreProperties>"""
        return zipXml(mapOf(
            "[Content_Types].xml" to """<?xml version="1.0" encoding="UTF-8"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/><Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/><Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/></Types>""",
            "_rels/.rels" to """<?xml version="1.0" encoding="UTF-8"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/><Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/></Relationships>""",
            "xl/workbook.xml" to workbook,
            "xl/_rels/workbook.xml.rels" to """<?xml version="1.0" encoding="UTF-8"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/><Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/></Relationships>""",
            "xl/worksheets/sheet1.xml" to worksheet,
            "xl/styles.xml" to styles,
            "docProps/core.xml" to core
        ))
    }

    /**
     * Creates a valid, editable PowerPoint Open XML presentation. Long documents are split
     * into sequential slides at paragraph boundaries; no source text is silently truncated.
     */
    fun createPptxBytes(title: String, body: String): ByteArray {
        val safeTitle = normalizeTitle(title)
        val content = normalizeDocumentBody(body)
        val paragraphs = content.split('\n')
        val slideChunks = mutableListOf<List<String>>()
        var current = mutableListOf<String>()
        var currentChars = 0
        paragraphs.forEach { paragraph ->
            val size = paragraph.length.coerceAtLeast(1)
            if (current.isNotEmpty() && currentChars + size > PPTX_SLIDE_TEXT_CHARS) {
                slideChunks += current.toList()
                current = mutableListOf()
                currentChars = 0
            }
            // A single very long paragraph is split into bounded, Unicode-safe chunks.
            if (size > PPTX_SLIDE_TEXT_CHARS) {
                var offset = 0
                while (offset < paragraph.length) {
                    var end = (offset + PPTX_SLIDE_TEXT_CHARS).coerceAtMost(paragraph.length)
                    // Do not split a UTF-16 surrogate pair across separate slide text nodes.
                    if (
                        end < paragraph.length &&
                        end > offset &&
                        Character.isHighSurrogate(paragraph[end - 1]) &&
                        Character.isLowSurrogate(paragraph[end])
                    ) {
                        end--
                    }
                    val part = paragraph.substring(offset, end)
                    if (current.isNotEmpty()) {
                        slideChunks += current.toList()
                        current = mutableListOf()
                        currentChars = 0
                    }
                    slideChunks += listOf(part)
                    offset = end
                }
            } else {
                current += paragraph
                currentChars += size
            }
        }
        if (current.isNotEmpty()) slideChunks += current.toList()
        if (slideChunks.isEmpty()) slideChunks += listOf("")

        val slideIds = slideChunks.indices.joinToString("") { index ->
            """<p:sldId id="${256 + index}" r:id="rId${index + 1}"/>"""
        }
        val slideRelationships = slideChunks.indices.joinToString("") { index ->
            """<Relationship Id="rId${index + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="slides/slide${index + 1}.xml"/>"""
        }
        val entries = linkedMapOf<String, String>()
        entries["[Content_Types].xml"] = """<?xml version="1.0" encoding="UTF-8"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
<Default Extension="xml" ContentType="application/xml"/>
<Override PartName="/ppt/presentation.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"/>
<Override PartName="/ppt/slideMasters/slideMaster1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideMaster+xml"/>
<Override PartName="/ppt/slideLayouts/slideLayout1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml"/>
<Override PartName="/ppt/theme/theme1.xml" ContentType="application/vnd.openxmlformats-officedocument.theme+xml"/>
<Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>
${slideChunks.indices.joinToString("") { index ->
    """<Override PartName="/ppt/slides/slide${index + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slide+xml"/>"""
}}
</Types>"""
        entries["_rels/.rels"] = """<?xml version="1.0" encoding="UTF-8"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="ppt/presentation.xml"/>
<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>
</Relationships>"""
        entries["docProps/core.xml"] = """<?xml version="1.0" encoding="UTF-8"?>
<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/">
<dc:title>${xmlEscape(safeTitle)}</dc:title><dc:creator>DEADSHOT AI</dc:creator>
</cp:coreProperties>"""
        entries["ppt/presentation.xml"] = """<?xml version="1.0" encoding="UTF-8"?>
<p:presentation xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
<p:sldMasterIdLst><p:sldMasterId id="2147483648" r:id="rId${slideChunks.size + 1}"/></p:sldMasterIdLst>
<p:sldIdLst>${slideIds}</p:sldIdLst>
<p:sldSz cx="12192000" cy="6858000" type="screen16x9"/><p:notesSz cx="6858000" cy="9144000"/>
</p:presentation>"""
        entries["ppt/_rels/presentation.xml.rels"] = """<?xml version="1.0" encoding="UTF-8"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
${slideRelationships}
<Relationship Id="rId${slideChunks.size + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster" Target="slideMasters/slideMaster1.xml"/>
</Relationships>"""
        entries["ppt/slideMasters/slideMaster1.xml"] = """<?xml version="1.0" encoding="UTF-8"?>
<p:sldMaster xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
<p:cSld><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr></p:spTree></p:cSld>
<p:clrMap bg1="lt1" tx1="dk1" bg2="lt2" tx2="dk2" accent1="4472C4" accent2="ED7D31" accent3="A5A5A5" accent4="FFC000" accent5="5B9BD5" accent6="70AD47" hlink="0563C1" folHlink="954F72"/>
<p:sldLayoutIdLst><p:sldLayoutId id="1" r:id="rId1"/></p:sldLayoutIdLst>
<p:txStyles><p:titleStyle/><p:bodyStyle/><p:otherStyle/></p:txStyles>
</p:sldMaster>"""
        entries["ppt/slideMasters/_rels/slideMaster1.xml.rels"] = """<?xml version="1.0" encoding="UTF-8"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>
<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme" Target="../theme/theme1.xml"/>
</Relationships>"""
        entries["ppt/slideLayouts/slideLayout1.xml"] = """<?xml version="1.0" encoding="UTF-8"?>
<p:sldLayout xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" type="blank" preserve="1">
<p:cSld name="Blank"><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr></p:spTree></p:cSld>
<p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr>
</p:sldLayout>"""
        entries["ppt/slideLayouts/_rels/slideLayout1.xml.rels"] = """<?xml version="1.0" encoding="UTF-8"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster" Target="../slideMasters/slideMaster1.xml"/>
</Relationships>"""
        entries["ppt/theme/theme1.xml"] = """<?xml version="1.0" encoding="UTF-8"?>
<a:theme xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" name="DEADSHOT">
<a:themeElements><a:clrScheme name="DEADSHOT"><a:dk1><a:srgbClr val="102438"/></a:dk1><a:lt1><a:srgbClr val="FFFFFF"/></a:lt1><a:dk2><a:srgbClr val="203040"/></a:dk2><a:lt2><a:srgbClr val="F2F5F8"/></a:lt2><a:accent1><a:srgbClr val="4472C4"/></a:accent1><a:accent2><a:srgbClr val="ED7D31"/></a:accent2><a:accent3><a:srgbClr val="A5A5A5"/></a:accent3><a:accent4><a:srgbClr val="FFC000"/></a:accent4><a:accent5><a:srgbClr val="5B9BD5"/></a:accent5><a:accent6><a:srgbClr val="70AD47"/></a:accent6><a:hlink><a:srgbClr val="0563C1"/></a:hlink><a:folHlink><a:srgbClr val="954F72"/></a:folHlink></a:clrScheme>
<a:fontScheme name="Aptos"><a:majorFont><a:latin typeface="Aptos Display"/></a:majorFont><a:minorFont><a:latin typeface="Aptos"/></a:minorFont></a:fontScheme>
<a:fmtScheme name="Office"><a:fillStyleLst><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:fillStyleLst><a:lnStyleLst><a:ln w="6350"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln></a:lnStyleLst><a:effectStyleLst><a:effectStyle><a:effectLst/></a:effectStyle></a:effectStyleLst><a:bgFillStyleLst><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:bgFillStyleLst></a:fmtScheme>
</a:themeElements></a:theme>"""
        slideChunks.forEachIndexed { index, chunk ->
            val titleText = if (index == 0) safeTitle else "${safeTitle} · ${index + 1}"
            val titleShape = """<p:sp><p:nvSpPr><p:cNvPr id="2" name="Title"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr><p:spPr><a:xfrm><a:off x="650000" y="350000"/><a:ext cx="10800000" cy="900000"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom><a:noFill/><a:ln><a:noFill/></a:ln></p:spPr><p:txBody><a:bodyPr/><a:lstStyle/><a:p><a:r><a:rPr lang="en-US" sz="2600" b="1"/><a:t>${xmlEscape(titleText)}</a:t></a:r><a:endParaRPr lang="en-US"/></a:p></p:txBody></p:sp>"""
            val bodyParagraphs = chunk.joinToString("") { paragraph ->
                """<a:p><a:pPr marL="0" indent="0"/><a:r><a:rPr lang="en-US" sz="1600"/><a:t xml:space="preserve">${xmlEscape(paragraph)}</a:t></a:r><a:endParaRPr lang="en-US"/></a:p>"""
            }
            val bodyShape = """<p:sp><p:nvSpPr><p:cNvPr id="3" name="Body"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr><p:spPr><a:xfrm><a:off x="650000" y="1450000"/><a:ext cx="10800000" cy="4900000"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom><a:noFill/><a:ln><a:noFill/></a:ln></p:spPr><p:txBody><a:bodyPr wrap="square" lIns="0" rIns="0" tIns="0" bIns="0"/><a:lstStyle/>${bodyParagraphs}</p:txBody></p:sp>"""
            entries["ppt/slides/slide${index + 1}.xml"] = """<?xml version="1.0" encoding="UTF-8"?>
<p:sld xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
<p:cSld><p:bg><p:bgPr><a:solidFill><a:srgbClr val="FFFFFF"/></a:solidFill><a:effectLst/></p:bgPr></p:bg><p:spTree>
<p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr>
${titleShape}${bodyShape}
</p:spTree></p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sld>"""
            entries["ppt/slides/_rels/slide${index + 1}.xml.rels"] = """<?xml version="1.0" encoding="UTF-8"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>
</Relationships>"""
        }
        return zipXml(entries)
    }

    fun parseCsv(source: String): List<List<String>> {
        if (source.isBlank()) return emptyList()
        val rows = mutableListOf<List<String>>()
        val row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var index = 0
        while (index < source.length) {
            val ch = source[index]
            when {
                quoted && ch == '"' && index + 1 < source.length && source[index + 1] == '"' -> {
                    cell.append('"'); index++
                }
                ch == '"' -> quoted = !quoted
                ch == ',' && !quoted -> { row += cell.toString(); cell.setLength(0) }
                (ch == '\n' || ch == '\r') && !quoted -> {
                    if (ch == '\r' && index + 1 < source.length && source[index + 1] == '\n') index++
                    row += cell.toString(); cell.setLength(0)
                    if (row.any { it.isNotEmpty() }) rows += row.toList()
                    row.clear()
                }
                else -> cell.append(ch)
            }
            index++
        }
        require(!quoted) { "CSV contains an unterminated quoted cell." }
        row += cell.toString()
        if (row.any { it.isNotEmpty() }) rows += row.toList()
        require(rows.isNotEmpty()) { "CSV has no non-empty rows." }
        return rows
    }

    private fun normalizeTitle(value: String): String {
        val result = value.trim().replace(Regex("\\s+"), " ").take(180)
        require(result.isNotBlank()) { "Document title is required." }
        return result
    }

    private fun normalizeDocumentBody(value: String): String {
        val result = value.replace("\r\n", "\n").replace('\r', '\n').trim()
        require(result.isNotBlank() && result.length <= MAX_DOCUMENT_CHARS) {
            "Document content must be present and at most 200,000 characters."
        }
        return result
    }

    private fun normalizeSheetName(value: String): String =
        value.trim().replace(Regex("""[\\/?*\[\]:]"""), "_").take(31).ifBlank { "Sheet1" }

    private fun isSafeNumericCell(value: String): Boolean {
        val text = value.trim()
        if (text.isBlank() || text.startsWith("=") || text.startsWith("+")) return false
        if (text.startsWith("-") && text.length > 1 && !text[1].isDigit()) return false
        if (text.length > 1 && text.startsWith('0') && text[1].isDigit()) return false
        return text.toBigDecimalOrNull() != null
    }

    private fun columnName(column: Int): String {
        require(column > 0)
        var n = column
        val result = StringBuilder()
        while (n > 0) {
            val rem = (n - 1) % 26
            result.append(('A'.code + rem).toChar())
            n = (n - 1) / 26
        }
        return result.reverse().toString()
    }

    private fun xmlEscape(value: String): String = buildString(value.length) {
        value.forEach { char ->
            when (char) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> if (char == '\t' || char == '\n' || char == '\r' || char >= ' ') append(char)
            }
        }
    }

    private fun zipXml(entries: Map<String, String>): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output, Charsets.UTF_8).use { zip ->
            entries.forEach { (name, value) ->
                zip.putNextEntry(ZipEntry(name).apply { time = 0L })
                zip.write(value.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }
}
