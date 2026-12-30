package com.deadshot.ai.core.board

import com.deadshot.ai.core.agent.AgentExecutionStatus
import com.deadshot.ai.core.agent.AgentRoleSkillBindings
import com.deadshot.ai.core.agent.AgentTask
import com.deadshot.ai.core.agent.AgentWorkerResult
import com.deadshot.ai.core.agent.SpecialistWorkerAdapter
import com.deadshot.ai.core.agent.SpecialistWorkerRegistry
import com.deadshot.ai.core.character.CharacterRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardMeetingControllerTest {
    @Test fun createsThreeMemberBoardAndUsesOnePlaybackBoundSpeaker() {
        val controller = controller()
        val id = meetingId()
        val created = controller.create(id, BoardTeamId.NORMAL, "Ship a release", listOf(
            BoardAgendaItem("architecture", "Architecture", "Review constraints")
        ))
        assertEquals(listOf("normal_n1", "normal_n2", "normal_n3"), created.participantIds)
        controller.activate(id)
        val started = controller.beginMemberPlayback(id, "normal_n1", "research_evidence")
        assertEquals("speaker.normal.n1", started.activeSpeakerId)
        assertEquals(BoardMemberState.SPEAKING, started.memberStates["normal_n1"])
        assertEquals(BoardMemberState.LISTENING, started.memberStates["normal_n2"])
        controller.recordMemberTurn(id, "normal_n1", "research_evidence", "Evidence-backed summary")
        controller.endMemberPlayback(id, "normal_n1")
        assertNull(controller.get(id)!!.activeSpeakerId)
    }

    @Test fun rejectsUnassignedRoleAndConcurrentSpeaker() {
        val controller = controller()
        val id = meetingId()
        controller.create(id, BoardTeamId.DARK, "Incident triage", listOf(
            BoardAgendaItem("scope", "Scope", "Inspect supplied evidence")
        ))
        controller.activate(id)
        assertThrows(IllegalArgumentException::class.java) {
            controller.beginMemberPlayback(id, "dark_d1", "forensics_defense")
        }
        controller.beginMemberPlayback(id, "dark_d1", "cyber_intelligence")
        assertThrows(IllegalArgumentException::class.java) {
            controller.beginMemberPlayback(id, "dark_d2", "security_engineering")
        }
    }

    @Test fun storesOwnerTurnsDecisionsDissentAndBlocksFinalMinutesWithoutVerifier() {
        val store = MemoryPersistence()
        val controller = controller(store)
        val id = meetingId()
        controller.create(id, BoardTeamId.DARK, "Defensive review", listOf(
            BoardAgendaItem("review", "Review", "Review owner-supplied code")
        ))
        controller.activate(id)
        controller.recordOwnerTurn(id, "D2, check the supplied code.")
        controller.addDecision(id, "Use offline static review.")
        controller.addDisagreement(id, "Severity needs contextual review.")
        controller.addUnresolvedItem(id, "No runtime artifact was provided.")
        controller.pause(id)
        assertThrows(IllegalStateException::class.java) {
            controller.finish(id, "Decision and dissent preserved.")
        }
        val restored = controller(store).get(id)!!
        assertEquals(BoardMeetingStatus.PAUSED, restored.status)
        assertNull(restored.minutes)
        assertEquals(1, restored.decisions.size)
        assertEquals(1, restored.disagreements.size)
        assertEquals(1, restored.unresolvedItems.size)
        assertEquals(1, restored.turns.size)
    }

    @Test fun ownerCanInterruptOnlyAfterMemberPlaybackStopEvent() {
        val controller = controller()
        val id = meetingId()
        controller.create(id, BoardTeamId.NORMAL, "Owner review", listOf(
            BoardAgendaItem("review", "Review", "Owner asks for a clarification")
        ))
        controller.activate(id)
        controller.beginMemberPlayback(id, "normal_n2", "video_editor")
        controller.interruptMemberPlayback(id)
        controller.recordOwnerTurn(id, "Pause and explain the engineering risk.")
        assertEquals("speaker.owner", controller.get(id)!!.turns.single().speakerId)
        assertNull(controller.get(id)!!.activeSpeakerId)
    }

    @Test fun mixedSkillBatchKeepsIndividualFailuresButMarksPartialResultsReady() {
        val controller = controller()
        val id = meetingId()
        controller.create(id, BoardTeamId.NORMAL, "Production task", listOf(
            BoardAgendaItem("production", "Production", "Review multiple assigned skills")
        ))
        controller.activate(id)
        val results = controller.recordWorkerResults(
            id,
            "normal_n2",
            listOf(
                AgentWorkerResult(
                    taskId = "skill-task-video",
                    roleId = "video_editor",
                    status = AgentExecutionStatus.FAILED,
                    output = "Video editor adapter failed.",
                    adapterId = null,
                    adapterVersion = null
                ),
                AgentWorkerResult(
                    taskId = "skill-task-timeline",
                    roleId = "timeline_editor",
                    status = AgentExecutionStatus.SUCCEEDED_UNVERIFIED,
                    output = "Timeline review completed without a verification receipt.",
                    adapterId = null,
                    adapterVersion = null
                )
            )
        )
        assertEquals(BoardMemberState.RESULT_READY, results.memberStates["normal_n2"])
        assertEquals(
            listOf(AgentExecutionStatus.FAILED, AgentExecutionStatus.SUCCEEDED_UNVERIFIED),
            results.turns.mapNotNull { it.executionStatus }
        )
    }

    @Test fun processDeathRecoversActivePlaybackAsPausedWithoutStaleSpeaker() {
        val store = MemoryPersistence()
        val controller = controller(store)
        val id = meetingId()
        controller.create(id, BoardTeamId.DARK, "Recovery", listOf(
            BoardAgendaItem("evidence", "Evidence", "Review supplied logs")
        ))
        controller.activate(id)
        controller.beginMemberPlayback(id, "dark_d1", "cyber_intelligence")

        val restored = controller(store).get(id)!!
        assertEquals(BoardMeetingStatus.PAUSED, restored.status)
        assertNull(restored.activeSpeakerId)
        assertTrue(restored.memberStates.values.all { it == BoardMemberState.PAUSED })
    }

    @Test fun agendaAdvancesInOrderAndOwnerFollowUpGetsABoundedNewCheckpoint() {
        val controller = controller()
        val id = meetingId()
        val created = controller.create(id, BoardTeamId.NORMAL, "Agenda", listOf(
            BoardAgendaItem("objective", "Objective", "Agree on the scope"),
            BoardAgendaItem("challenge", "Challenge", "Surface risks and dissent"),
            BoardAgendaItem("decision", "Decision", "Capture the final decision")
        ))
        assertEquals("objective", created.activeAgendaItemId)
        assertTrue(created.completedAgendaItemIds.isEmpty())
        controller.activate(id)

        val challenge = controller.advanceAgenda(id)
        assertEquals("challenge", challenge.activeAgendaItemId)
        assertEquals(listOf("objective"), challenge.completedAgendaItemIds)

        val decision = controller.advanceAgenda(id)
        assertEquals("decision", decision.activeAgendaItemId)

        val finishedAgenda = controller.advanceAgenda(id)
        assertNull(finishedAgenda.activeAgendaItemId)
        assertEquals(3, finishedAgenda.completedAgendaItemIds.size)

        val followUp = controller.reopenAgendaForFollowUp(id)
        assertEquals("follow-up-1", followUp.activeAgendaItemId)
        assertEquals(4, followUp.agenda.size)
        assertEquals(3, followUp.completedAgendaItemIds.size)
    }

    @Test fun refusesTwoConcurrentBoardMeetings() {
        val controller = controller()
        controller.create(meetingId(), BoardTeamId.NORMAL, "First", listOf(
            BoardAgendaItem("a", "A", "First agenda")
        ))
        assertThrows(IllegalArgumentException::class.java) {
            controller.create("board-00000000-0000-0000-0000-000000000002", BoardTeamId.DARK, "Second", listOf(
                BoardAgendaItem("b", "B", "Second agenda")
            ))
        }
    }

    private fun controller(store: BoardMeetingPersistence? = null) =
        BoardMeetingController(BoardRosterResolver(CharacterRegistry(), workerRegistry()), store)

    private fun workerRegistry(): SpecialistWorkerRegistry {
        val registry = SpecialistWorkerRegistry()
        BoardTeamCatalog.definitions().flatMap { it.members }.flatMap { it.roleIds }.distinct().forEach { roleId ->
            registry.register(FakeWorker(roleId, AgentRoleSkillBindings.find(roleId)!!.requiredEngineId))
        }
        return registry
    }

    private class FakeWorker(
        override val roleId: String,
        override val requiredEngineId: String
    ) : SpecialistWorkerAdapter {
        override val adapterId = "board-test-$roleId"
        override val version = "test"
        override suspend fun execute(task: AgentTask): AgentWorkerResult =
            error("Controller test must not dispatch worker tasks.")
    }

    private class MemoryPersistence : BoardMeetingPersistence {
        private var sessions: List<BoardMeetingSession> = emptyList()
        override fun loadAll() = sessions
        override fun saveAll(sessions: List<BoardMeetingSession>) { this.sessions = sessions.toList() }
    }

    private fun meetingId() = "board-00000000-0000-0000-0000-000000000001"
}
