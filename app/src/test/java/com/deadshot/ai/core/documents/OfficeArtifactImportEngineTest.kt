package com.deadshot.ai.core.documents

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class OfficeArtifactImportEngineTest {
    @Test fun importsUtf8CsvAndRemovesByteOrderMark() {
        val bytes = "\uFEFFName,Amount\nAlice,125".toByteArray(Charsets.UTF_8)
        val imported = OfficeArtifactImportEngine.importBytes(bytes, "text/csv", "sales.csv")
        assertEquals("sales", imported.title)
        assertEquals(OfficeArtifactFormat.XLSX, imported.suggestedFormat)
        assertEquals("Name,Amount\nAlice,125", imported.body)
    }

    @Test fun importsMarkdownAsUtf8TextWithoutStrippingMarkup() {
        val imported = OfficeArtifactImportEngine.importBytes(
            "# DEADSHOT notes\n\n**Secure local storage**".toByteArray(Charsets.UTF_8),
            "text/markdown",
            "readme.md"
        )
        assertEquals("readme", imported.title)
        assertEquals("# DEADSHOT notes\n\n**Secure local storage**", imported.body)
    }

    @Test fun importsPlainTextFromStream() {
        val root = createTempDirectory()
        try {
            val imported = "Bangla document body".byteInputStream().use { input ->
                OfficeArtifactImportEngine.importStream(input, "text/plain", "notes.txt", root, 0L)
            }
            assertEquals(OfficeArtifactFormat.DOCX, imported.suggestedFormat)
            assertEquals("Bangla document body", imported.body)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun streamsOfficeArchiveLargerThanLegacyTwelveMiBLimit() {
        val root = createTempDirectory()
        val archive = File(root, "large.docx")
        try {
            ZipOutputStream(FileOutputStream(archive)).use { zip ->
                zip.setLevel(Deflater.NO_COMPRESSION)
                zip.putNextEntry(ZipEntry("word/document.xml"))
                zip.write(
                    """<?xml version="1.0"?><w:document xmlns:w="urn:test"><w:body><w:p><w:r><w:t>Streaming import works</w:t></w:r></w:p></w:body></w:document>"""
                        .toByteArray(Charsets.UTF_8)
                )
                zip.closeEntry()

                zip.putNextEntry(ZipEntry("custom/opaque-attachment.bin"))
                val buffer = ByteArray(32 * 1024)
                var seed = 0x12345678
                repeat(13 * 1024 * 1024 / buffer.size) {
                    for (index in buffer.indices) {
                        seed = seed xor (seed shl 13)
                        seed = seed xor (seed ushr 17)
                        seed = seed xor (seed shl 5)
                        buffer[index] = seed.toByte()
                    }
                    zip.write(buffer)
                }
                zip.closeEntry()
            }
            assertTrue("Fixture must exceed the old compressed byte ceiling.", archive.length() > 12L * 1024L * 1024L)

            val imported = FileInputStream(archive).use { input ->
                OfficeArtifactImportEngine.importStream(input, OfficeArtifactFormat.DOCX.mimeType, "large.docx", root, 0L)
            }
            assertEquals("Streaming import works", imported.body)
            assertFalse("Temporary OOXML staging must be cleaned.", root.listFiles().orEmpty().any {
                it.isDirectory && it.name.startsWith("deadshot-office-import-")
            })
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun generatedPptxIsAnEditableMultiSlidePackageAndCanBeReimported() {
        val root = createTempDirectory()
        val archive = File(root, "generated.pptx")
        try {
            val body = "Opening paragraph\n" + "Editable presentation content ".repeat(180)
            val bytes = OfficeArtifactEngine.createPptxBytes("DEADSHOT presentation", body)
            assertTrue(bytes.size > 1_000)
            FileOutputStream(archive).use { it.write(bytes) }

            java.util.zip.ZipFile(archive).use { zip ->
                assertTrue(zip.getEntry("[Content_Types].xml") != null)
                assertTrue(zip.getEntry("ppt/presentation.xml") != null)
                assertTrue(zip.getEntry("ppt/slides/slide1.xml") != null)
                assertTrue(zip.getEntry("ppt/slides/slide2.xml") != null)
                assertTrue(zip.getEntry("ppt/slides/_rels/slide1.xml.rels") != null)
            }

            val imported = FileInputStream(archive).use { input ->
                OfficeArtifactImportEngine.importStream(
                    input,
                    OfficeArtifactFormat.PPTX.mimeType,
                    "generated.pptx",
                    root,
                    0L
                )
            }
            assertEquals(OfficeArtifactFormat.PPTX, imported.suggestedFormat)
            assertTrue(imported.body.contains("DEADSHOT presentation"))
            assertTrue(imported.body.contains("Opening paragraph"))
            assertTrue(imported.body.contains("Editable presentation content"))
            assertTrue(imported.body.indexOf("SLIDE 1") < imported.body.indexOf("SLIDE 2"))
            assertFalse(root.listFiles().orEmpty().any {
                it.isDirectory && it.name.startsWith("deadshot-office-import-")
            })
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun generatedPptxPreservesEmojiWhenLongParagraphCrossesSlideBoundary() {
        val root = createTempDirectory()
        val archive = File(root, "unicode-presentation.pptx")
        try {
            val emoji = "\uD83D\uDE80"
            val body = "a".repeat(2_399) + emoji + "b".repeat(2_500)
            FileOutputStream(archive).use { output ->
                output.write(OfficeArtifactEngine.createPptxBytes("Unicode", body))
            }

            val imported = FileInputStream(archive).use { input ->
                OfficeArtifactImportEngine.importStream(
                    input,
                    OfficeArtifactFormat.PPTX.mimeType,
                    "unicode-presentation.pptx",
                    root,
                    0L
                )
            }
            assertTrue(imported.body.contains(emoji))
            assertFalse(imported.body.contains("\uFFFD"))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun importsPptxSlidesInNumericOrder() {
        val root = createTempDirectory()
        val archive = File(root, "presentation.pptx")
        try {
            ZipOutputStream(FileOutputStream(archive)).use { zip ->
                // Deliberately write slide 2 first; the importer must sort by slide number.
                zip.putNextEntry(ZipEntry("ppt/slides/slide2.xml"))
                zip.write(
                    """<?xml version="1.0"?><p:sld xmlns:p="urn:ppt" xmlns:a="urn:drawing"><p:cSld><a:p><a:r><a:t>Second slide</a:t></a:r></a:p></p:cSld></p:sld>"""
                        .toByteArray(Charsets.UTF_8)
                )
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("ppt/slides/slide1.xml"))
                zip.write(
                    """<?xml version="1.0"?><p:sld xmlns:p="urn:ppt" xmlns:a="urn:drawing"><p:cSld><a:p><a:r><a:t>First slide</a:t></a:r></a:p></p:cSld></p:sld>"""
                        .toByteArray(Charsets.UTF_8)
                )
                zip.closeEntry()
            }

            val imported = FileInputStream(archive).use { input ->
                OfficeArtifactImportEngine.importStream(
                    input,
                    OfficeArtifactFormat.PPTX.mimeType,
                    "presentation.pptx",
                    root,
                    0L
                )
            }
            assertEquals(OfficeArtifactFormat.PPTX, imported.suggestedFormat)
            assertTrue(imported.body.indexOf("SLIDE 1") < imported.body.indexOf("SLIDE 2"))
            assertTrue(imported.body.indexOf("First slide") < imported.body.indexOf("Second slide"))
            assertFalse(root.listFiles().orEmpty().any {
                it.isDirectory && it.name.startsWith("deadshot-office-import-")
            })
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun importsXlsxFormulaAsLiteralTextWithoutEvaluatingIt() {
        val root = createTempDirectory()
        val archive = File(root, "sheet.xlsx")
        try {
            ZipOutputStream(FileOutputStream(archive)).use { zip ->
                zip.putNextEntry(ZipEntry("xl/workbook.xml"))
                zip.write(
                    """<?xml version="1.0"?><workbook xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="Sheet1" sheetId="1" r:id="rId1"/></sheets></workbook>"""
                        .toByteArray(Charsets.UTF_8)
                )
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("xl/_rels/workbook.xml.rels"))
                zip.write(
                    """<?xml version="1.0"?><Relationships><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/></Relationships>"""
                        .toByteArray(Charsets.UTF_8)
                )
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
                zip.write(
                    """<?xml version="1.0"?><worksheet xmlns="urn:test"><sheetData><row r="1"><c r="A1" t="inlineStr"><is><t>Value</t></is></c><c r="B1"><f>SUM(1,2)</f><v>3</v></c></row></sheetData></worksheet>"""
                        .toByteArray(Charsets.UTF_8)
                )
                zip.closeEntry()
            }
            val imported = FileInputStream(archive).use { input ->
                OfficeArtifactImportEngine.importStream(input, OfficeArtifactFormat.XLSX.mimeType, "sheet.xlsx", root, 0L)
            }
            assertEquals("SHEET Sheet1\nValue,\"=SUM(1,2)\"", imported.body)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun importsEveryXlsxWorksheetInNumericOrder() {
        val root = createTempDirectory()
        val archive = File(root, "multi-sheet.xlsx")
        try {
            ZipOutputStream(FileOutputStream(archive)).use { zip ->
                // Workbook order intentionally differs from worksheet part numbering and ZIP order.
                zip.putNextEntry(ZipEntry("xl/workbook.xml"))
                zip.write(
                    """<?xml version="1.0"?><workbook xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="Transactions" sheetId="1" r:id="rId1"/><sheet name="Summary" sheetId="2" r:id="rId2"/></sheets></workbook>"""
                        .toByteArray(Charsets.UTF_8)
                )
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("xl/_rels/workbook.xml.rels"))
                zip.write(
                    """<?xml version="1.0"?><Relationships><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/><Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/></Relationships>"""
                        .toByteArray(Charsets.UTF_8)
                )
                zip.closeEntry()
                // ZIP order deliberately starts with sheet 2; workbook order is authoritative.
                zip.putNextEntry(ZipEntry("xl/worksheets/sheet2.xml"))
                zip.write(
                    """<?xml version="1.0"?><worksheet xmlns="urn:test"><sheetData><row r="1"><c r="A1" t="inlineStr"><is><t>Second sheet value</t></is></c></row></sheetData></worksheet>"""
                        .toByteArray(Charsets.UTF_8)
                )
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
                zip.write(
                    """<?xml version="1.0"?><worksheet xmlns="urn:test"><sheetData><row r="1"><c r="A1" t="inlineStr"><is><t>First sheet value</t></is></c></row></sheetData></worksheet>"""
                        .toByteArray(Charsets.UTF_8)
                )
                zip.closeEntry()
            }

            val imported = FileInputStream(archive).use { input ->
                OfficeArtifactImportEngine.importStream(
                    input,
                    OfficeArtifactFormat.XLSX.mimeType,
                    "multi-sheet.xlsx",
                    root,
                    0L
                )
            }

            assertTrue(imported.body.indexOf("SHEET Transactions") < imported.body.indexOf("SHEET Summary"))
            assertTrue(imported.body.indexOf("Second sheet value") < imported.body.indexOf("First sheet value"))
            assertFalse(root.listFiles().orEmpty().any {
                it.isDirectory && it.name.startsWith("deadshot-office-import-")
            })
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun rejectsOfficeArchiveExpansionWhenLiveStorageReserveLeavesNoHeadroom() {
        val root = createTempDirectory()
        val archive = File(root, "low-storage.docx")
        try {
            ZipOutputStream(FileOutputStream(archive)).use { zip ->
                zip.putNextEntry(ZipEntry("word/document.xml"))
                zip.write(
                    """<w:document xmlns:w="urn:test"><w:body><w:p><w:r><w:t>Insufficient storage</w:t></w:r></w:p></w:body></w:document>"""
                        .toByteArray(Charsets.UTF_8)
                )
                zip.closeEntry()
            }

            val failure = assertThrows(IllegalArgumentException::class.java) {
                FileInputStream(archive).use { input ->
                    OfficeArtifactImportEngine.importStream(
                        input,
                        OfficeArtifactFormat.DOCX.mimeType,
                        "low-storage.docx",
                        root,
                        Long.MAX_VALUE
                    )
                }
            }
            assertTrue(failure.message.orEmpty().contains("safe storage budget"))
            assertFalse(root.listFiles().orEmpty().any {
                it.isDirectory && it.name.startsWith("deadshot-office-import-")
            })
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun rejectsZipPathTraversalAndCleansTemporaryFiles() {
        val root = createTempDirectory()
        val archive = File(root, "unsafe.docx")
        try {
            ZipOutputStream(FileOutputStream(archive)).use { zip ->
                zip.putNextEntry(ZipEntry("../outside.xml"))
                zip.write("<x/>".toByteArray())
                zip.closeEntry()
            }
            assertThrows(IllegalArgumentException::class.java) {
                FileInputStream(archive).use { input ->
                    OfficeArtifactImportEngine.importStream(input, OfficeArtifactFormat.DOCX.mimeType, "unsafe.docx", root, 0L)
                }
            }
            assertFalse(root.listFiles().orEmpty().any {
                it.isDirectory && it.name.startsWith("deadshot-office-import-")
            })
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun rejectsDocxDtdAndExternalEntityDeclarations() {
        val root = createTempDirectory()
        val archive = File(root, "external-entity.docx")
        try {
            ZipOutputStream(FileOutputStream(archive)).use { zip ->
                zip.putNextEntry(ZipEntry("word/document.xml"))
                zip.write(
                    """<?xml version="1.0"?>
                        <!DOCTYPE w:document [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>
                        <w:document xmlns:w="urn:test"><w:body><w:p><w:r><w:t>&xxe;</w:t></w:r></w:p></w:body></w:document>
                    """.trimIndent().toByteArray(Charsets.UTF_8)
                )
                zip.closeEntry()
            }
            assertThrows(org.xml.sax.SAXException::class.java) {
                FileInputStream(archive).use { input ->
                    OfficeArtifactImportEngine.importStream(input, OfficeArtifactFormat.DOCX.mimeType, "external-entity.docx", root, 0L)
                }
            }
            assertFalse(root.listFiles().orEmpty().any {
                it.isDirectory && it.name.startsWith("deadshot-office-import-")
            })
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun pdfImportIsRejectedInsteadOfPretendingToExtractText() {
        val failure = assertThrows(UnsupportedOperationException::class.java) {
            OfficeArtifactImportEngine.importBytes(
                byteArrayOf(0x25, 0x50, 0x44, 0x46),
                "application/pdf",
                "scan.pdf"
            )
        }
        assertTrue(failure.message.orEmpty().contains("OCR/text extraction engine"))
    }

    @Test fun enforcesEditorTextBudgetRatherThanInputByteLimit() {
        val root = createTempDirectory()
        try {
            val oversizedText = "x".repeat(OfficeArtifactImportEngine.MAX_TEXT_BUFFER_CHARS + 1)
            assertThrows(IllegalArgumentException::class.java) {
                oversizedText.byteInputStream().use { input ->
                    OfficeArtifactImportEngine.importStream(input, "text/plain", "large.txt", root, 0L)
                }
            }
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun cancellationStopsStreamingAndRemovesStagedXml() {
        val root = createTempDirectory()
        val archive = File(root, "cancel.docx")
        try {
            ZipOutputStream(FileOutputStream(archive)).use { zip ->
                zip.putNextEntry(ZipEntry("word/document.xml"))
                zip.write("""<w:document xmlns:w="urn:test"><w:body/></w:document>""".toByteArray())
                zip.closeEntry()
            }
            assertThrows(java.io.InterruptedIOException::class.java) {
                FileInputStream(archive).use { input ->
                    OfficeArtifactImportEngine.importStream(
                        input,
                        OfficeArtifactFormat.DOCX.mimeType,
                        "cancel.docx",
                        root,
                        0L,
                        isCancelled = { true }
                    )
                }
            }
            assertFalse(root.listFiles().orEmpty().any {
                it.isDirectory && it.name.startsWith("deadshot-office-import-")
            })
        } finally {
            root.deleteRecursively()
        }
    }

    private fun createTempDirectory(): File =
        File(System.getProperty("java.io.tmpdir"), "deadshot-office-test-${System.nanoTime()}").apply {
            check(mkdirs()) { "Could not create test temporary directory." }
        }
}
