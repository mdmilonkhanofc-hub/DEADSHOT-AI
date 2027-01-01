package com.deadshot.ai.core.agent

import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalAgentBoardroomDialogueTest {
    @Test
    fun boardroomPromptRequiresDirectResponsesToEarlierSpeakers() {
        val prompt = PersonalAgentPromptComposer.boardroom(
            profile = PersonalAgentCatalog.find("muse")!!,
            topic = "Orb 2.0",
            previousTurns = "NEXA: Keep the Orb simple and readable.",
            round = 1,
            totalRounds = 2
        )
        assertTrue(prompt.contains("sequential live discussion"))
        assertTrue(prompt.contains("directly address at least one previous speaker"))
        assertTrue(prompt.contains("NEXA: Keep the Orb simple and readable."))
    }

    @Test
    fun emptyDiscussionContextMarksTheFirstSpeakerAsOpener() {
        val prompt = PersonalAgentPromptComposer.boardroom(
            profile = PersonalAgentCatalog.find("nexa")!!,
            topic = "Orb 2.0",
            previousTurns = "",
            round = 1,
            totalRounds = 2
        )
        assertTrue(prompt.contains("You are opening the discussion"))
        assertTrue(prompt.contains("PRIVATE OWNER BOARDROOM"))
    }
}
