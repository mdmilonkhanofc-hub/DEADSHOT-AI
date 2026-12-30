package com.deadshot.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.deadshot.ai.core.documents.OfficeArtifactEngine
import com.deadshot.ai.core.documents.OfficeArtifactImportEngine
import com.deadshot.ai.core.documents.OfficeArtifactFormat
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OfficeArtifactEngineInstrumentedTest {
    @Test fun nativePdfEngineProducesARealPdfDocument() {
        val bytes = OfficeArtifactEngine.createPdfBytes(
            "Bangla report",
            "প্রথম অনুচ্ছেদ।\nদ্বিতীয় অনুচ্ছেদ।"
        )
        assertTrue(bytes.size > 100)
        assertEquals("%PDF-", String(bytes.copyOfRange(0, 5), Charsets.US_ASCII))
    }

    @Test fun docxAndXlsxRoundTripThroughRealOoxmlPackages() {
        val docx = OfficeArtifactEngine.createDocxBytes("Research", "Line one\nLine two")
        val docxEntries = unzip(docx)
        assertTrue(docxEntries.containsKey("word/document.xml"))
        val importedDocx = OfficeArtifactImportEngine.importBytes(
            docx,
            OfficeArtifactFormat.DOCX.mimeType,
            "research.docx"
        )
        assertTrue(importedDocx.body.contains("Line one"))
        assertTrue(importedDocx.body.contains("Line two"))

        val xlsx = OfficeArtifactEngine.createXlsxBytes(
            "Numbers",
            "Name,Amount,Formula\nAlice,125,=SUM(A1:A2)"
        )
        val xlsxEntries = unzip(xlsx)
        assertTrue(xlsxEntries.containsKey("xl/worksheets/sheet1.xml"))
        val importedXlsx = OfficeArtifactImportEngine.importBytes(
            xlsx,
            OfficeArtifactFormat.XLSX.mimeType,
            "numbers.xlsx"
        )
        assertTrue(importedXlsx.body.contains("Alice"))
        assertTrue(importedXlsx.body.contains("=SUM(A1:A2)"))
    }

    private fun unzip(bytes: ByteArray): Map<String, String> {
        val result = linkedMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                result[entry.name] = zip.readBytes().toString(Charsets.UTF_8)
                zip.closeEntry()
            }
        }
        return result
    }
}
