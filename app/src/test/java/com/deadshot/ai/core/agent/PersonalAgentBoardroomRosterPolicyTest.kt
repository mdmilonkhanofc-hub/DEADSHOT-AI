package com.deadshot.ai.core.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalAgentBoardroomRosterPolicyTest {
    @Test fun defaultsMatchTheThreeBoardroomModes() {
        assertEquals(
            listOf("nexa", "muse", "pulse"),
            AgentBoardroomRosterPolicy.defaultParticipantIds(AgentBoardroomMode.NORMAL_ONLY)
        )
        assertEquals(
            listOf("forge", "phantom", "atlas"),
            AgentBoardroomRosterPolicy.defaultParticipantIds(AgentBoardroomMode.DARK_ONLY)
        )
        assertEquals(6, AgentBoardroomRosterPolicy.defaultParticipantIds(AgentBoardroomMode.MIXED).size)
    }

    @Test fun normalOnlyRejectsDarkParticipants() {
        assertThrows(IllegalArgumentException::class.java) {
            AgentBoardroomRosterPolicy.validate(AgentBoardroomMode.NORMAL_ONLY, listOf("nexa", "forge"))
        }
    }

    @Test fun darkOnlyRejectsNormalParticipants() {
        assertThrows(IllegalArgumentException::class.java) {
            AgentBoardroomRosterPolicy.validate(AgentBoardroomMode.DARK_ONLY, listOf("forge", "muse"))
        }
    }


    @Test fun dynamicSpecialistsCanJoinUpToTwelveSeats() {
        val template = PersonalAgentCatalog.find("forge")!!
        val specialist = template.copy(
            id = "specialist-test",
            displayName = "Test Specialist",
            domain = "Testing",
            characterIdentityId = "personal-agent.specialist-test",
            animationProfileId = "agent-motion.specialist-test",
            voiceCharacterId = "agent.specialist.specialist-test"
        )
        val profiles = PersonalAgentCatalog.all + specialist
        val defaults = AgentBoardroomRosterPolicy.defaultParticipantIds(AgentBoardroomMode.MIXED, profiles)
        assertEquals(7, defaults.size)
        val selected = AgentBoardroomRosterPolicy.validate(
            AgentBoardroomMode.MIXED, defaults, profiles
        )
        assertEquals(7, selected.size)
        assertEquals("specialist-test", selected.last().id)
    }

    @Test fun mixedAllowsBothAndRejectsDuplicatesOrUnknownIds() {
        val selected = AgentBoardroomRosterPolicy.validate(
            AgentBoardroomMode.MIXED,
            listOf("nexa", "forge", "atlas")
        )
        assertEquals(3, selected.size)
        assertTrue(selected.any { it.mode == PersonalAgentMode.NORMAL })
        assertTrue(selected.any { it.mode == PersonalAgentMode.DARK })
        assertThrows(IllegalArgumentException::class.java) {
            AgentBoardroomRosterPolicy.validate(AgentBoardroomMode.MIXED, listOf("nexa", "nexa"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            AgentBoardroomRosterPolicy.validate(AgentBoardroomMode.MIXED, listOf("nexa", "not-registered"))
        }
    }

    @Test
    fun mixedBoardHasThreeNormalAndThreeDarkMembers() {
        val participants = AgentBoardroomRosterPolicy.defaultParticipantIds(AgentBoardroomMode.MIXED)
        assertEquals(6, participants.size)
        assertEquals(3, participants.count { PersonalAgentCatalog.find(it)?.mode == PersonalAgentMode.NORMAL })
        assertEquals(3, participants.count { PersonalAgentCatalog.find(it)?.mode == PersonalAgentMode.DARK })
    }
}
