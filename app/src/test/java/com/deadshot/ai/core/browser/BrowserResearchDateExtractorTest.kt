package com.deadshot.ai.core.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserResearchDateExtractorTest {
    @Test
    fun keepsPublicationAndReportedEventDatesSeparate() {
        val page = """
            URL: https://publisher.example/report
            Published: January 2, 2027
            The incident occurred on 2026-12-28 according to the agency statement.
        """.trimIndent()

        val candidates = BrowserResearchDateExtractor.extract(page)

        assertEquals(2, candidates.size)
        assertEquals(BrowserResearchDateKind.PUBLICATION_OR_UPDATE, candidates[0].kind)
        assertEquals("January 2, 2027", candidates[0].dateText)
        assertEquals(BrowserResearchDateKind.REPORTED_EVENT, candidates[1].kind)
        assertEquals("2026-12-28", candidates[1].dateText)
    }

    @Test
    fun unlabeledDatesRemainAmbiguousRatherThanBeingGuessed() {
        val candidates = BrowserResearchDateExtractor.extract(
            "The report references 2026-11-14 and provides no date label."
        )

        assertEquals(1, candidates.size)
        assertEquals(BrowserResearchDateKind.AMBIGUOUS, candidates.single().kind)
    }

    @Test
    fun conflictingLabelsAreNotAssignedToEitherDateRole() {
        val candidates = BrowserResearchDateExtractor.extract(
            "Published and incident date: 2026-10-09"
        )

        assertEquals(BrowserResearchDateKind.AMBIGUOUS, candidates.single().kind)
    }

    @Test
    fun ignoresRelativeDatesAndBoundsCandidateCount() {
        val page = (1..10).joinToString("\n") { index ->
            "Updated on 2026-01-" + index.toString().padStart(2, '0')
        } + "\nYesterday the event occurred."

        val candidates = BrowserResearchDateExtractor.extract(page, maxCandidates = 3)

        assertEquals(3, candidates.size)
        assertTrue(candidates.all { it.kind == BrowserResearchDateKind.PUBLICATION_OR_UPDATE })
    }
}
