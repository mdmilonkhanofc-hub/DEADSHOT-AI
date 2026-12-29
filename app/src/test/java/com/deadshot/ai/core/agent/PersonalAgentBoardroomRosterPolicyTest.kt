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
}
