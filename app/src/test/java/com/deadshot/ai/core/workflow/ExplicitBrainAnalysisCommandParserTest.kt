package com.deadshot.ai.core.workflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExplicitBrainAnalysisCommandParserTest {
    @Test fun ordinaryChatDoesNotTriggerParallelProviderFanout() {
        assertNull(ExplicitBrainAnalysisCommandParser.parse("Explain how photosynthesis works."))
        assertNull(ExplicitBrainAnalysisCommandParser.parse("এই বিষয়টি সহজভাবে বুঝিয়ে বলো।"))
    }

    @Test fun explicitEnglishFactCheckInvokesIndependentReviewLane() {
        assertEquals(
            ExplicitBrainAnalysisMode.INDEPENDENT_REVIEW,
            ExplicitBrainAnalysisCommandParser.parse("Fact-check this answer and identify unsupported claims.")
        )
        assertEquals(
            ExplicitBrainAnalysisMode.INDEPENDENT_REVIEW,
            ExplicitBrainAnalysisCommandParser.parse("Cross-check this response.")
        )
    }

    @Test fun explicitBanglaReviewInvokesIndependentReviewLane() {
        assertEquals(
            ExplicitBrainAnalysisMode.INDEPENDENT_REVIEW,
            ExplicitBrainAnalysisCommandParser.parse("স্বতন্ত্রভাবে যাচাই করে ভুলগুলো বের করো।")
        )
        assertEquals(
            ExplicitBrainAnalysisMode.INDEPENDENT_REVIEW,
            ExplicitBrainAnalysisCommandParser.parse("এই রিপোর্টের স্বাধীন পর্যালোচনা করো।")
        )
    }

    @Test fun explicitEnglishParallelRequestInvokesParallelCoordinator() {
        assertEquals(
            ExplicitBrainAnalysisMode.PARALLEL,
            ExplicitBrainAnalysisCommandParser.parse("Run parallel research on the two approaches.")
        )
        assertEquals(
            ExplicitBrainAnalysisMode.PARALLEL,
            ExplicitBrainAnalysisCommandParser.parse("Analyze this from multiple perspectives.")
        )
    }

    @Test fun explicitBanglaParallelRequestInvokesParallelCoordinator() {
        assertEquals(
            ExplicitBrainAnalysisMode.PARALLEL,
            ExplicitBrainAnalysisCommandParser.parse("বিষয়টি সমান্তরালভাবে বিশ্লেষণ করো।")
        )
        assertEquals(
            ExplicitBrainAnalysisMode.PARALLEL,
            ExplicitBrainAnalysisCommandParser.parse("একাধিক দৃষ্টিকোণ থেকে গবেষণা করো।")
        )
    }

    @Test fun scopedPersonalAgentRunCannotTriggerGlobalParallelProviderFanout() {
        val ownerAllowlist = setOf("research_skill")
        assertNull(
            ExplicitBrainAnalysisCommandParser.parse(
                "Run parallel research and cross-check it.",
                allowedSkillIds = ownerAllowlist
            )
        )
    }
}
