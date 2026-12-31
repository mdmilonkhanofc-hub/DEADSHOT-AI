package com.deadshot.ai.core.documents

import org.junit.Assert.assertEquals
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

    @Test fun importsPlainTextForEditableDocumentExport() {
        val imported = OfficeArtifactImportEngine.importBytes(
            "Bangla document body".toByteArray(Charsets.UTF_8),
            "text/plain",
            "notes.txt"
        )
        assertEquals(OfficeArtifactFormat.DOCX, imported.suggestedFormat)
        assertEquals("Bangla document body", imported.body)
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

    @Test fun enforcesInputByteLimitBeforeParsing() {
        val oversize = ByteArray(OfficeArtifactImportEngine.MAX_INPUT_BYTES + 1)
        assertThrows(IllegalArgumentException::class.java) {
            OfficeArtifactImportEngine.importBytes(oversize, "text/plain", "large.txt")
        }
    }
}
