package com.deadshot.ai.core.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class RagImportFormatResolverTest {
    @Test
    fun infersPdfExtensionFromMimeWhenProviderOmitsFilenameExtension() {
        val result = RagImportFormatResolver.resolve(
            fileName = "quarterly-report",
            providerMimeType = "application/pdf"
        )

        assertEquals("quarterly-report", result.originalName)
        assertEquals("quarterly-report.pdf", result.parserFileName)
        assertEquals("pdf", result.extension)
        assertEquals("application/pdf", result.mimeType)
    }

    @Test
    fun resolvesOfficeOpenXmlAndMarkdownMimeTypes() {
        assertEquals(
            "docx",
            RagImportFormatResolver.resolve(
                "contract",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            ).extension
        )
        assertEquals(
            "xlsx",
            RagImportFormatResolver.resolve(
                "inventory",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            ).extension
        )
        assertEquals(
            "pptx",
            RagImportFormatResolver.resolve(
                "briefing",
                "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            ).extension
        )
        assertEquals(
            "md",
            RagImportFormatResolver.resolve("notes", "text/x-markdown").extension
        )
    }

    @Test
    fun keepsSupportedFilenameExtensionWhenProviderMimeIsMissing() {
        val result = RagImportFormatResolver.resolve("export.csv", null)
        assertEquals("export.csv", result.parserFileName)
        assertEquals("text/csv", result.mimeType)
    }

    @Test
    fun rejectsUnsupportedTypesAndSanitizesProviderFilename() {
        assertThrows(IllegalStateException::class.java) {
            RagImportFormatResolver.resolve("payload.exe", "application/octet-stream")
        }
        val result = RagImportFormatResolver.resolve(
            "private\nnotes",
            "text/plain"
        )
        assertEquals("private_notes", result.originalName)
        assertEquals("private_notes.txt", result.parserFileName)
    }
}
