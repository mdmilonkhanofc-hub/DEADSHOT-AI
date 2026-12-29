package com.deadshot.ai.core.board

import com.deadshot.ai.core.agent.AgentDataClass
import com.deadshot.ai.core.agent.AgentExecutionStatus
import com.deadshot.ai.core.agent.AgentRoleSkillBindings
import com.deadshot.ai.core.agent.AgentTask
import com.deadshot.ai.core.agent.AgentWorkerResult
import com.deadshot.ai.core.agent.SpecialistWorkerAdapter
import com.deadshot.ai.core.agent.SpecialistWorkerOrchestrator
import com.deadshot.ai.core.agent.SpecialistWorkerRegistry
import com.deadshot.ai.core.character.CharacterRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardMeetingWorkerCoordinatorTest {
    @Test fun dispatchesAssignedWorkersAndPersistsSpeakerScopedResults() = runBlocking {
        val registry = workerRegistry()
        val roster = BoardRosterResolver(CharacterRegistry(), registry)
        val controller = BoardMeetingController(roster)
        val meeting = controller.create(meetingId(), BoardTeamId.DARK, "Review supplied artifacts", listOf(
            BoardAgendaItem("scope", "Evidence scope", "Review only artifacts supplied by the owner")
        ))
        controller.activate(meeting.id)

        val result = coordinator(roster, controller, registry).executeRound(
            meeting.id,
            listOf(
                BoardRoleTaskRequest(
                    "cyber_intelligence", "Extract CVE and IOC indicators from this supplied advisory.",
                    dataClass = AgentDataClass.PUBLIC
                ),
                BoardRoleTaskRequest(
                    "security_engineering", "Review the supplied Kotlin source and return line-bound defensive findings."
                )
            )
        )
        assertEquals(2, result.memberResults.size)
        assertEquals(setOf("dark_d1", "dark_d2"), result.memberResults.map { it.characterId }.toSet())
        val stored = controller.get(meeting.id)!!
        assertEquals(2, stored.turns.size)
        assertTrue(stored.turns.all { it.executionStatus == AgentExecutionStatus.SUCCEEDED_UNVERIFIED })
        assertEquals("speaker.dark.d1", stored.turns.first().speakerId)
        assertEquals("speaker.dark.d2", stored.turns.last().speakerId)
    }

    @Test fun darkRepositoryTasksRequireExactGithubOriginAndOwnerDataConsent() {
        val registry = workerRegistry()
        val roster = BoardRosterResolver(CharacterRegistry(), registry)
        val controller = BoardMeetingController(roster)
        val meeting = controller.create(meetingId(), BoardTeamId.DARK, "Repository review", listOf(
            BoardAgendaItem("repo", "Repository", "Review an explicitly selected owner repository")
        ))
        controller.activate(meeting.id)
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking {
                coordinator(roster, controller, registry).executeRound(
                    meeting.id,
                    listOf(
                        BoardRoleTaskRequest(
                            "dark_code_engineer", "GITHUB_ACTION: LIST_BRANCHES",
                            dataClass = AgentDataClass.PERSONAL,
                            allowNetwork = true,
                            allowedOrigins = setOf("evil.example"),
                            ownerApprovedDataTransfer = true
                        )
                    )
                )
            }
        }
    }

    @Test fun normalBoardCannotDispatchDarkOnlyRoles() {
        val registry = workerRegistry()
        val roster = BoardRosterResolver(CharacterRegistry(), registry)
        val controller = BoardMeetingController(roster)
        val meeting = controller.create(meetingId(), BoardTeamId.NORMAL, "Planning", listOf(
            BoardAgendaItem("plan", "Plan", "Discuss the owner task")
        ))
        controller.activate(meeting.id)
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking {
                coordinator(roster, controller, registry).executeRound(
                    meeting.id,
                    listOf(BoardRoleTaskRequest("dark_code_engineer", "GITHUB_ACTION: LIST_BRANCHES"))
                )
            }
        }
    }

    private fun coordinator(
        roster: BoardRosterResolver,
        controller: BoardMeetingController,
        registry: SpecialistWorkerRegistry
    ) = BoardMeetingWorkerCoordinator(roster, controller, SpecialistWorkerOrchestrator(registry))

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
        override val adapterId = "board-round-test-$roleId"
        override val version = "test-1"
        override suspend fun execute(task: AgentTask): AgentWorkerResult =
            AgentWorkerResult(
                taskId = task.id,
                roleId = task.roleId,
                status = AgentExecutionStatus.SUCCEEDED_UNVERIFIED,
                output = "Analysis complete. This is a test result; no external side effect was executed.",
                adapterId = adapterId,
                adapterVersion = version
            )
    }

    private fun meetingId() = "board-00000000-0000-0000-0000-000000000333"
}
