package com.deadshot.ai.core.board

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardTaskFitSelectorTest {
    @Test
    fun selectsOnlyRolesRelevantToAYouTubeProductionRequest() {
        val selected = BoardTaskFitSelector.select(
            BoardTeamId.NORMAL,
            "Create a YouTube video with a script and thumbnail."
        )
        val byRole = selected.associateBy { it.roleId }

        assertTrue(byRole.containsKey("youtube_strategist"))
        assertTrue(byRole.containsKey("documentary_scriptwriter"))
        assertTrue(byRole.containsKey("thumbnail_metadata"))
        assertFalse(byRole.containsKey("sound_designer"))
        assertFalse(byRole.containsKey("copyright_auditor"))
    }

    @Test
    fun supportsBanglaRoleSignals() {
        val selected = BoardTaskFitSelector.select(
            BoardTeamId.NORMAL,
            "একটি ভিডিও তৈরি করো এবং থাম্বনেইল বানাও।"
        )

        assertTrue(selected.any { it.roleId == "video_editor" })
        assertTrue(selected.any { it.roleId == "thumbnail_metadata" })
        assertFalse(selected.any { it.roleId == "youtube_strategist" })
    }

    @Test
    fun materializationRequestSelectsTimelineMaterializerNotTimelineEditor() {
        val selected = BoardTaskFitSelector.select(
            BoardTeamId.NORMAL,
            "Materialize the approved narration and storyboard into an editable scene timeline."
        )

        assertTrue(selected.any { it.roleId == "timeline_materializer" })
        assertFalse(selected.any { it.roleId == "timeline_editor" })
    }

    @Test
    fun banglaSceneTimelineCreationSelectsTimelineMaterializer() {
        val selected = BoardTaskFitSelector.select(
            BoardTeamId.NORMAL,
            "অনুমোদিত ন্যারেশন ও স্টোরিবোর্ড থেকে দৃশ্য টাইমলাইন তৈরি করো।"
        )

        assertTrue(selected.any { it.roleId == "timeline_materializer" })
        assertFalse(selected.any { it.roleId == "timeline_editor" })
    }

    @Test
    fun timelineReviewStillSelectsTimelineEditor() {
        val selected = BoardTaskFitSelector.select(
            BoardTeamId.NORMAL,
            "N2: review the video timeline and clip timing."
        )

        assertTrue(selected.any { it.roleId == "timeline_editor" })
        assertFalse(selected.any { it.roleId == "timeline_materializer" })
    }

    @Test
    fun securityModuleIsNotStartedForAGenericSecurityReview() {
        val selected = BoardTaskFitSelector.select(
            BoardTeamId.DARK,
            "Perform a static security review of the supplied configuration."
        )

        assertEquals(listOf("security_engineering"), selected.map { it.roleId })
    }

    @Test
    fun explicitOfflineSecurityModuleRequestSelectsOnlyTheModuleAnalyst() {
        val selected = BoardTaskFitSelector.select(
            BoardTeamId.DARK,
            "Run the 19-module offline security analyzer on this supplied text."
        )

        assertEquals(listOf("security_module_analyst"), selected.map { it.roleId })
    }

    @Test
    fun neverCrossesTeamBoundaryOrAutoRoutesRepositoryWrites() {
        val darkSelections = BoardTaskFitSelector.select(
            BoardTeamId.DARK,
            "Review GitHub repository code and commit a fix."
        )
        val normalSelections = BoardTaskFitSelector.select(
            BoardTeamId.NORMAL,
            "Analyze a CVE and triage supplied incident logs."
        )

        assertTrue(darkSelections.all { it.memberCharacterId.startsWith("dark_") })
        assertFalse(darkSelections.any { it.roleId == "dark_code_engineer" })
        assertTrue(normalSelections.isEmpty())
    }

    @Test
    fun unknownRequestDoesNotWakeEverySpecialist() {
        assertTrue(BoardTaskFitSelector.select(BoardTeamId.NORMAL, "Explain this topic.").isEmpty())
        assertTrue(BoardTaskFitSelector.select(BoardTeamId.DARK, "একটু কথা বলো।").isEmpty())
    }

    @Test
    fun noMemberReceivesMoreThanEightDistinctSkills() {
        val selected = BoardTaskFitSelector.select(
            BoardTeamId.NORMAL,
            "documentary story script visual storyboard animation voiceover sound music video editing timeline thumbnail metadata copyright YouTube analytics research source evidence fact check QA project archive workflow schedule"
        )

        selected.groupBy { it.memberCharacterId }.values.forEach { memberSelections ->
            assertTrue(memberSelections.size <= BoardTaskFitSelector.MAX_SKILLS_PER_MEMBER)
            assertEquals(
                memberSelections.size,
                memberSelections.map { it.roleId }.distinct().size
            )
        }
    }
}
