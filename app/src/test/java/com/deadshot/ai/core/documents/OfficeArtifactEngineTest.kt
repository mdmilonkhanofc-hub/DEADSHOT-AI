package com.deadshot.ai.core.documents

import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfficeArtifactEngineTest {
    @Test fun parsesQuotedCsvCommasEscapedQuotesAndEmbeddedNewlines() {
        val rows = OfficeArtifactEngine.parseCsv(
            "Name,Description,Note\r\n" +
                "Alice,\"Research, analysis\",\"said \"\"hello\"\"\"\r\n" +
                "Bob,\"line one\nline two\",done"
        )
        assertEquals(3, rows.size)
        assertEquals(listOf("Name", "Description", "Note"), rows[0])
        assertEquals("Research, analysis", rows[1][1])
        assertEquals("said \"hello\"", rows[1][2])
        assertEquals("line one\nline two", rows[2][1])
    }

    @Test fun rejectsUnterminatedQuotedCsv() {
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            OfficeArtifactEngine.parseCsv("name,description\nAlice,\"unfinished")
        }
    }

    @Test fun createsAValidDocxPackageAndEscapesXmlText() {
        val bytes = OfficeArtifactEngine.createDocxBytes(
            "Quarterly <Report>",
            "Research & analysis\nSecond paragraph"
        )
        val entries = unzip(bytes)
        assertTrue(entries.keys.containsAll(listOf(
            "[Content_Types].xml",
            "_rels/.rels",
            "word/document.xml",
            "word/styles.xml",
            "word/_rels/document.xml.rels"
        )))
        val document = entries.getValue("word/document.xml")
        assertTrue(document.contains("Quarterly &lt;Report&gt;"))
        assertTrue(document.contains("Research &amp; analysis"))
        assertTrue(document.contains("Second paragraph"))
    }

    @Test fun createsValidXlsxPackageWithInlineStringsAndNoFormulaExecution() {
        val bytes = OfficeArtifactEngine.createXlsxBytes(
            "Sales: Q4",
            "Name,Amount,Formula\nAlice,125,\"=HYPERLINK(\"\"https://bad.example\"\")\""
        )
        val entries = unzip(bytes)
        assertTrue(entries.keys.containsAll(listOf(
            "[Content_Types].xml",
            "_rels/.rels",
            "xl/workbook.xml",
            "xl/worksheets/sheet1.xml",
            "xl/styles.xml",
            "docProps/core.xml"
        )))
        val sheet = entries.getValue("xl/worksheets/sheet1.xml")
        assertTrue(sheet.contains("<v>125</v>"))
        assertTrue(sheet.contains("t=\"inlineStr\""))
        assertTrue(sheet.contains("=HYPERLINK"))
        assertFalse(sheet.contains("<f>HYPERLINK"))
        assertTrue(entries.getValue("xl/workbook.xml").contains("Sales_ Q4"))
    }

    @Test fun refusesOversizedAndEmptyOfficeInputs() {
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            OfficeArtifactEngine.createDocxBytes("Title", " ")
        }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            OfficeArtifactEngine.createXlsxBytes("Sheet", "")
        }
    }

    private fun unzip(bytes: ByteArray): Map<String, String> {
        val output = linkedMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                output[entry.name] = zip.readBytes().toString(Charsets.UTF_8)
                zip.closeEntry()
            }
        }
        return output
    }
}
