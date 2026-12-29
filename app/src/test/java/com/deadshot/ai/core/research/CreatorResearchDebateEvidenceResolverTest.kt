package com.deadshot.ai.core.research

import com.deadshot.ai.core.media.CreatorClaimReviewStatus
import com.deadshot.ai.core.media.CreatorResearchEvidenceLedger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CreatorResearchDebateEvidenceResolverTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun onlyOwnerReviewedVerifiedClaimsResolveIntoDebate() {
        val root = temporary.newFolder("creator-projects")
        val project = java.io.File(root, "project_1234").apply { mkdirs() }
        val ledger = CreatorResearchEvidenceLedger(project)
        val pending = ledger.savePending(
            claimId = "claim_pending",
            claimText = "A pending research claim.",
            sourceTitle = "Source A",
            sourceUrl = "https://example.org/source-a",
            excerpt = "This exact source excerpt is long enough for review."
        )
        val verified = ledger.savePending(
            claimId = "claim_verified",
            claimText = "A verified research claim.",
            sourceTitle = "Source B",
            sourceUrl = "https://example.org/source-b",
            excerpt = "This second exact source excerpt is also long enough."
        )
        ledger.review(
            verified.claimId,
            CreatorClaimReviewStatus.VERIFIED,
            "owner",
            1_700_000_000_000L
        )
        val resolver = CreatorResearchDebateEvidenceResolver(root)

        assertNull(resolver.resolve(pending.claimId))
        val resolved = resolver.resolve(verified.claimId)
        assertNotNull(resolved)
        assertEquals(verified.claimId, resolved!!.evidenceId)
        assertEquals("project_1234", resolved.projectId)
        assertEquals(verified.claimText, resolved.claimText)
        assertEquals(verified.sourceUrl, resolved.sourceUrl)
        assertEquals(verified.supportingExcerpt, resolved.supportingExcerpt)
        assertEquals("owner", resolved.reviewedBy)
        assertEquals(1_700_000_000_000L, resolved.reviewedAtEpochMillis)
    }

    @Test fun duplicateClaimIdsAcrossProjectsAreRejectedAsAmbiguous() {
        val root = temporary.newFolder("ambiguous-projects")
        listOf("project_1234", "project_5678").forEach { projectId ->
            val project = java.io.File(root, projectId).apply { mkdirs() }
            val ledger = CreatorResearchEvidenceLedger(project)
            val claim = ledger.savePending(
                claimId = "shared_claim",
                claimText = "A claim with a project-local duplicate ID.",
                sourceTitle = "Source for " + projectId,
                sourceUrl = "https://example.org/" + projectId,
                excerpt = "An exact source excerpt stored in " + projectId + "."
            )
            ledger.review(claim.claimId, CreatorClaimReviewStatus.VERIFIED, "owner", 1_700_000_000_000L)
        }
        val resolver = CreatorResearchDebateEvidenceResolver(root)
        assertNull(resolver.resolve("shared_claim"))
    }

    @Test fun missingMalformedOrUnreviewedIdsNeverResolve() {
        val root = temporary.newFolder("empty-projects")
        val project = java.io.File(root, "project_5678").apply { mkdirs() }
        val ledger = CreatorResearchEvidenceLedger(project)
        ledger.savePending(
            claimId = "pending_claim",
            claimText = "Pending only.",
            sourceTitle = "Source",
            sourceUrl = "https://example.org/source",
            excerpt = "An exact source excerpt that has not been reviewed."
        )
        val resolver = CreatorResearchDebateEvidenceResolver(root)

        assertNull(resolver.resolve("not present"))
        assertNull(resolver.resolve("../pending_claim"))
        assertNull(resolver.resolve("pending_claim"))
    }
}
