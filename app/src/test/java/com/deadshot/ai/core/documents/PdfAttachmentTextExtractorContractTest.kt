package com.deadshot.ai.core.documents

import org.junit.Assert.assertEquals
import org.junit.Test

class PdfAttachmentTextExtractorContractTest {
    @Test
    fun pdfOutputFormatRemainsPdf() {
        assertEquals("pdf", OfficeArtifactFormat.PDF.extension)
        assertEquals("application/pdf", OfficeArtifactFormat.PDF.mimeType)
    }
}
