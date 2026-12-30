package com.deadshot.ai.core.skills

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.deadshot.ai.core.media.CreatorClaimReviewStatus
import com.deadshot.ai.core.media.CreatorChartPoint
import com.deadshot.ai.core.media.CreatorMapPoint
import com.deadshot.ai.core.media.CreatorResearchEvidence

class CreatorResearchContextPolicyTest {
    @Test
    fun researchContextIsBoundedToFourThousandCharacters() {
        val records = (1..20).map { index ->
            evidence("clm_$index", "evidence ".repeat(120))
        }
        val context = CreatorResearchContextPolicy.format(records)
        assertTrue(context.length <= CreatorResearchContextPolicy.MAX_CHARS)
    }

    @Test
    fun researchContextRemovesControlCharactersButPreservesLineBoundaries() {
        val record = evidence(
            "clm_control",
            "Claim A: 42\u0000\u0001\nClaim B: 84\tunits"
        )
        val context = CreatorResearchContextPolicy.format(listOf(record))
        assertTrue(context.contains("Claim A: 42\nClaim B: 84\tunits"))
        assertFalse(context.any {
            Character.isISOControl(it) && it != '\n' && it != '\r' && it != '\t'
        })
    }

    @Test
    fun sourceContextIsBuiltFromExactHostLedgerExcerpt() {
        val record = evidence(
            "clm_source_1",
            "The measured revenue was 18.5 million in 2025. Coordinates were 23.8103 and 90.4125."
        )
        val context = CreatorResearchContextPolicy.format(listOf(record))
        assertTrue(context.contains("CLAIM_ID: clm_source_1"))
        assertTrue(context.contains("18.5 million"))
        assertTrue(context.contains("23.8103 and 90.4125"))
        assertTrue(context.contains("EXACT_SUPPORTING_EXCERPT_BEGIN"))
    }

    @Test
    fun chartNumberMustExistInTheSamePendingClaimExcerpt() {
        val record = evidence("clm_a", "Observed value: 18.5 percent.")
        assertTrue(CreatorResearchContextPolicy.supportsChartPoint(
            CreatorChartPoint("a", "2025", 18.5, "clm_a"), listOf(record)
        ))
        assertFalse(CreatorResearchContextPolicy.supportsChartPoint(
            CreatorChartPoint("b", "2025", 81.5, "clm_a"), listOf(record)
        ))
        assertFalse(CreatorResearchContextPolicy.supportsChartPoint(
            CreatorChartPoint("c", "2025", 18.5, "clm_missing"), listOf(record)
        ))
    }

    @Test
    fun mapNeedsBothCoordinatesInOnePendingClaimExcerpt() {
        val record = evidence("clm_map", "Recorded site coordinates: 23.8103, 90.4125.")
        assertTrue(CreatorResearchContextPolicy.supportsMapPoint(
            CreatorMapPoint("site", "Dhaka", 23.8103, 90.4125, "clm_map"), listOf(record)
        ))
        assertFalse(CreatorResearchContextPolicy.supportsMapPoint(
            CreatorMapPoint("site", "Dhaka", 23.8103, 91.0000, "clm_map"), listOf(record)
        ))
    }

    @Test
    fun verifiedOrRejectedRecordsCannotEnterThePendingVisualEvidenceGate() {
        val verified = evidence("clm_verified", "Value: 7.", CreatorClaimReviewStatus.VERIFIED)
        val rejected = evidence("clm_rejected", "Value: 7.", CreatorClaimReviewStatus.REJECTED)
        val point = CreatorChartPoint("p", "Value", 7.0, "clm_verified")
        assertFalse(CreatorResearchContextPolicy.supportsChartPoint(point, listOf(verified, rejected)))
    }

    private fun evidence(
        claimId: String,
        excerpt: String,
        status: CreatorClaimReviewStatus = CreatorClaimReviewStatus.PENDING
    ) = CreatorResearchEvidence(
        claimId = claimId,
        claimText = "Test claim",
        sourceTitle = "Test source",
        sourceUrl = "https://example.invalid/source",
        supportingExcerpt = excerpt,
        publishedDate = "2025",
        reviewedBy = null,
        reviewedAtEpochMillis = null,
        status = status
    )
}
