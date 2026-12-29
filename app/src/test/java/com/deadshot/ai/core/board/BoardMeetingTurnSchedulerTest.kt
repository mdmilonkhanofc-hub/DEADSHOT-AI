package com.deadshot.ai.core.board

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardMeetingTurnSchedulerTest {
    @Test
    fun ownerCanTargetOnlyTheRequestedNormalBoardSeat() {
        val plan = BoardMeetingTurnScheduler.plan(
            session(BoardTeamId.NORMAL),
            "N2: review the video timeline and clip timing."
        )

        assertEquals(listOf("normal_n2"), plan.members.map { it.memberCharacterId })
        assertEquals(setOf("timeline_editor"), plan.members.single().skills.map { it.roleId }.toSet())
    }

    @Test
    fun ownerCanTargetOnlyTheRequestedDarkBoardSeat() {
        val plan = BoardMeetingTurnScheduler.plan(
            session(BoardTeamId.DARK),
            "D2: perform a static security review of this configuration."
        )

        assertEquals(listOf("dark_d2"), plan.members.map { it.memberCharacterId })
        assertEquals(listOf("security_engineering"), plan.members.single().skills.map { it.roleId })
    }

    @Test
    fun unaddressedRequestsUseCanonicalRosterOrder() {
        val plan = BoardMeetingTurnScheduler.plan(
            session(BoardTeamId.NORMAL),
            "Research evidence and create a video timeline and YouTube thumbnail."
        )

        assertEquals(
            listOf("normal_n1", "normal_n2", "normal_n3"),
            plan.members.map { it.memberCharacterId }
        )
        assertEquals("objective", plan.agendaItem?.id)
    }

    @Test
    fun explicitTargetWithNoMatchingRoleDoesNotFallBackToAnotherSeat() {
        val plan = BoardMeetingTurnScheduler.plan(
            session(BoardTeamId.NORMAL),
            "N3: perform a source evidence review."
        )

        assertTrue(plan.isEmpty)
        assertTrue(plan.targetedMemberIds.contains("normal_n3"))
    }

    @Test
    fun explicitRegisteredRoleIdCanBeRoutedDirectly() {
        val plan = BoardMeetingTurnScheduler.plan(
            session(BoardTeamId.DARK),
            "D2: security_module_analyst run the offline defensive analyzer batch."
        )

        assertEquals(listOf("security_module_analyst"), plan.members.single().skills.map { it.roleId })
    }

    @Test
    fun targetFromOtherTeamBlocksMatchingRoleInsteadOfFallingBack() {
        val plan = BoardMeetingTurnScheduler.plan(
            session(BoardTeamId.NORMAL),
            "D2: please handle video editing."
        )

        assertTrue(plan.isEmpty)
        assertEquals(setOf("dark_d2"), plan.targetedMemberIds)
    }

    @Test
    fun mixedTargetsAcrossTeamsBlockTheWholeRound() {
        val plan = BoardMeetingTurnScheduler.plan(
            session(BoardTeamId.NORMAL),
            "N2 video editing and D2 security review."
        )

        assertTrue(plan.isEmpty)
        assertEquals(setOf("normal_n2", "dark_d2"), plan.targetedMemberIds)
    }

    private fun session(teamId: BoardTeamId) = BoardMeetingSession(
        id = "board-00000000-0000-0000-0000-000000000004",
        teamId = teamId,
        topic = "Owner-directed specialist review",
        participantIds = when (teamId) {
            BoardTeamId.NORMAL -> listOf("normal_n1", "normal_n2", "normal_n3")
            BoardTeamId.DARK -> listOf("dark_d1", "dark_d2", "dark_d3")
        },
        agenda = listOf(
            BoardAgendaItem("objective", "Owner objective", "Understand the requested outcome."),
            BoardAgendaItem("challenge", "Challenge", "Find gaps and dissent."),
            BoardAgendaItem("decision", "Decision", "Preserve decisions and unresolved items.")
        ),
        activeAgendaItemId = "objective"
    )
}
