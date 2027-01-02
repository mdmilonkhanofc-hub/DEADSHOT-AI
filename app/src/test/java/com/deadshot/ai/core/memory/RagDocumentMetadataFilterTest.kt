package com.deadshot.ai.core.memory

import org.junit.Assert.assertThrows
import org.junit.Test

class RagDocumentMetadataFilterTest {
    @Test
    fun ownerScopeDoesNotAcceptAProjectOrAgentId() {
        assertThrows(IllegalArgumentException::class.java) {
            RagDocumentSearchFilter(
                scope = RagDocumentScope.OWNER,
                scopeId = "private-project"
            ).validate()
        }
    }

    @Test
    fun projectAndAgentScopesRequireAnExplicitStableId() {
        assertThrows(IllegalArgumentException::class.java) {
            RagDocumentSearchFilter(scope = RagDocumentScope.PROJECT).validate()
        }
        assertThrows(IllegalArgumentException::class.java) {
            RagDocumentSearchFilter(scope = RagDocumentScope.AGENT, scopeId = "../atlas").validate()
        }
        RagDocumentSearchFilter(
            scope = RagDocumentScope.PROJECT,
            scopeId = "project.finance-2027"
        ).validate()
        RagDocumentSearchFilter(
            scope = RagDocumentScope.AGENT,
            scopeId = "atlas"
        ).validate()
    }

    @Test
    fun rejectsInvalidTagAndDateRanges() {
        assertThrows(IllegalArgumentException::class.java) {
            RagDocumentSearchFilter(tags = setOf("tag with spaces")).validate()
        }
        assertThrows(IllegalArgumentException::class.java) {
            RagDocumentSearchFilter(
                importedAfterEpochMs = 2_000L,
                importedBeforeEpochMs = 1_000L
            ).validate()
        }
    }
}
