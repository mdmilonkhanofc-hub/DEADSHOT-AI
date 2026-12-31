package com.deadshot.ai.core.board

import com.deadshot.ai.core.agent.AgentDataClass
import com.deadshot.ai.core.agent.AgentRoleSkillBindings
import com.deadshot.ai.core.agent.AgentTask
import com.deadshot.ai.core.agent.AgentTaskScope
import com.deadshot.ai.core.agent.AgentWorkerResult
import com.deadshot.ai.core.agent.AgentExecutionStatus
import com.deadshot.ai.core.agent.SpecialistWorkerAdapter
import com.deadshot.ai.core.agent.SpecialistWorkerOrchestrator
import com.deadshot.ai.core.agent.SpecialistWorkerRegistry
import com.deadshot.ai.core.character.CharacterRegistry
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class BoardMemberSkillOrchestratorTest {
    @Test fun executesSeveralAssignedSkillsConcurrentlyAndReturnsPerSkillReport() = runBlocking {
        val active = AtomicInteger(0)
        val peak = AtomicInteger(0)
        val workerRegistry = workerRegistry(active, peak)
        val resolver = BoardRosterResolver(CharacterRegistry(), workerRegistry)
        val service = BoardMemberSkillOrchestrator(resolver, SpecialistWorkerOrchestrator(workerRegistry))
        val member = resolver.resolve(BoardTeamId.NORMAL).members.first { it.profile.characterId == "normal_n2" }
        val selectedRoles = listOf("video_editor", "timeline_editor", "sound_designer")
        val invocations = selectedRoles.map { roleId ->
            val role = member.roles.first { it.roleId == roleId }
            BoardMemberSkillInvocation(
                roleId = roleId,
                instruction = "Prepare and validate the requested production output for $roleId.",
                scope = AgentTaskScope(
                    allowedEngineIds = setOf(role.requiredEngineId),
                    dataClass = AgentDataClass.PUBLIC,
                    maxOutputChars = 4_000,
                    allowNetwork = false
                )
            )
        }

        val report = service.execute(BoardTeamId.NORMAL, "normal_n2", invocations)

        assertEquals(3, report.results.size)
        assertEquals(3, report.unverifiedCount)
        assertEquals(0, report.verifiedCount)
        assertEquals(selectedRoles.toSet(), report.results.map { it.roleId }.toSet())
        assertEquals(
            setOf("professional_video_editor", "creator_timeline_editor", "sound_designer"),
            report.results.map { it.skillId }.toSet()
        )
        assertTrue("Expected more than one role task to overlap.", peak.get() > 1)
        assertTrue(report.render().contains("UNVERIFIED: 3"))
    }

    @Test fun memberCannotInvokeAnotherMembersRole() {
        val registry = workerRegistry()
        val resolver = BoardRosterResolver(CharacterRegistry(), registry)
        val service = BoardMemberSkillOrchestrator(resolver, SpecialistWorkerOrchestrator(registry))
        val role = AgentRoleSkillBindings.find("video_editor")!!
        val invocation = BoardMemberSkillInvocation(
            "video_editor", "Run an assigned task.",
            AgentTaskScope(setOf(role.requiredEngineId), AgentDataClass.PUBLIC, 1_000, false)
        )

        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { service.execute(BoardTeamId.NORMAL, "normal_n1", listOf(invocation)) }
        }
    }

    @Test fun memberMissionCannotWidenTheRequiredEngineScope() {
        val registry = workerRegistry()
        val resolver = BoardRosterResolver(CharacterRegistry(), registry)
        val service = BoardMemberSkillOrchestrator(resolver, SpecialistWorkerOrchestrator(registry))
        val invocation = BoardMemberSkillInvocation(
            "video_editor", "Run an assigned task.",
            AgentTaskScope(setOf("unrelated-engine"), AgentDataClass.PUBLIC, 1_000, false)
        )

        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { service.execute(BoardTeamId.NORMAL, "normal_n2", listOf(invocation)) }
        }
    }

    @Test fun duplicateRolesAndOversizedBatchesAreRejected() {
        val registry = workerRegistry()
        val resolver = BoardRosterResolver(CharacterRegistry(), registry)
        val service = BoardMemberSkillOrchestrator(resolver, SpecialistWorkerOrchestrator(registry))
        val role = AgentRoleSkillBindings.find("video_editor")!!
        val valid = BoardMemberSkillInvocation(
            "video_editor", "Run an assigned task.",
            AgentTaskScope(setOf(role.requiredEngineId), AgentDataClass.PUBLIC, 1_000, false)
        )

        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { service.execute(BoardTeamId.NORMAL, "normal_n2", listOf(valid, valid)) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking {
                service.execute(
                    BoardTeamId.NORMAL, "normal_n2",
                    (1..BoardMemberSkillOrchestrator.MAX_SKILLS_PER_MEMBER_MISSION + 1).map {
                        valid.copy(roleId = "role-$it")
                    }
                )
            }
        }
    }

    private fun workerRegistry(
        active: AtomicInteger = AtomicInteger(0),
        peak: AtomicInteger = AtomicInteger(0)
    ): SpecialistWorkerRegistry {
        val registry = SpecialistWorkerRegistry()
        val roleIds = BoardTeamCatalog.definitions().flatMap { team ->
            team.members.flatMap { it.roleIds }
        }.distinct()
        roleIds.forEach { roleId ->
            val binding = AgentRoleSkillBindings.find(roleId)!!
            registry.register(FakeWorker(roleId, binding.requiredEngineId, active, peak))
        }
        return registry
    }

    private class FakeWorker(
        override val roleId: String,
        override val requiredEngineId: String,
        private val active: AtomicInteger,
        private val peak: AtomicInteger
    ) : SpecialistWorkerAdapter {
        override val adapterId = "board-bundle-test-$roleId"
        override val version = "test-1"

        override suspend fun execute(task: AgentTask): AgentWorkerResult {
            val nowActive = active.incrementAndGet()
            peak.updateAndGet { previous -> maxOf(previous, nowActive) }
            try {
                delay(40)
                return AgentWorkerResult(
                    taskId = task.id,
                    roleId = roleId,
                    status = AgentExecutionStatus.SUCCEEDED_UNVERIFIED,
                    output = "Unverified test output for $roleId",
                    adapterId = adapterId,
                    adapterVersion = version
                )
            } finally {
                active.decrementAndGet()
            }
        }
    }
}
