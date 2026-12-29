package com.deadshot.ai.core.board

import com.deadshot.ai.core.agent.AgentRoleCatalog
import com.deadshot.ai.core.agent.AgentRoleSkillBindings
import com.deadshot.ai.core.agent.AgentTask
import com.deadshot.ai.core.agent.AgentWorkerResult
import com.deadshot.ai.core.agent.SpecialistWorkerAdapter
import com.deadshot.ai.core.agent.SpecialistWorkerRegistry
import com.deadshot.ai.core.character.CharacterProfile
import com.deadshot.ai.core.character.CharacterRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardRosterResolverTest {
    @Test fun resolvesExactlyThreeRealMembersForBothTeams() {
        val resolver = resolver()
        val normal = resolver.resolve(BoardTeamId.NORMAL)
        val dark = resolver.resolve(BoardTeamId.DARK)

        assertEquals(3, normal.members.size)
        assertEquals(3, dark.members.size)
        assertEquals(listOf(1, 2, 3), normal.members.map { it.seatOrder })
        assertEquals(listOf(1, 2, 3), dark.members.map { it.seatOrder })
        assertEquals(setOf(BoardTeamId.NORMAL, BoardTeamId.DARK), resolver.resolveAll().map { it.teamId }.toSet())
        assertTrue((normal.members + dark.members).all { it.skillId.isNotBlank() && it.adapterId.isNotBlank() })
    }

    @Test fun rejectsMissingTeamDefinition() {
        val profiles = CharacterRegistry()
        val workers = workerRegistry(ROLE_IDS)
        assertThrows(IllegalArgumentException::class.java) {
            BoardRosterResolver(profiles, workers, listOf(team(BoardTeamId.NORMAL, NORMAL_IDS, NORMAL_ROLES)))
        }
    }

    @Test fun rejectsBoardWithWrongMemberCount() {
        val definitions = listOf(
            team(BoardTeamId.NORMAL, NORMAL_IDS.take(2), NORMAL_ROLES.take(2)),
            team(BoardTeamId.DARK, DARK_IDS, DARK_ROLES)
        )
        assertThrows(IllegalArgumentException::class.java) {
            BoardRosterResolver(CharacterRegistry(), workerRegistry(ROLE_IDS), definitions)
        }
    }

    @Test fun rejectsUnknownCharacterAndUnregisteredRole() {
        val unknownCharacter = listOf(
            team(BoardTeamId.NORMAL, listOf("missing.one", NORMAL_IDS[1], NORMAL_IDS[2]), NORMAL_ROLES),
            team(BoardTeamId.DARK, DARK_IDS, DARK_ROLES)
        )
        assertThrows(IllegalArgumentException::class.java) {
            BoardRosterResolver(CharacterRegistry(), workerRegistry(ROLE_IDS), unknownCharacter)
        }

        val unknownRole = listOf(
            team(BoardTeamId.NORMAL, NORMAL_IDS, listOf("made_up_role", NORMAL_ROLES[1], NORMAL_ROLES[2])),
            team(BoardTeamId.DARK, DARK_IDS, DARK_ROLES)
        )
        assertThrows(IllegalArgumentException::class.java) {
            BoardRosterResolver(CharacterRegistry(), workerRegistry(ROLE_IDS), unknownRole)
        }
    }

    @Test fun rejectsRoleWithoutActiveWorkerAdapter() {
        val workers = workerRegistry(ROLE_IDS.dropLast(1))
        assertThrows(IllegalArgumentException::class.java) {
            BoardRosterResolver(CharacterRegistry(), workers, definitions())
        }
    }

    @Test fun rejectsDuplicateMemberOrRoleAndRequiresThreeDistinctSeats() {
        val duplicateMember = listOf(
            team(BoardTeamId.NORMAL, listOf(NORMAL_IDS[0], NORMAL_IDS[0], NORMAL_IDS[2]), NORMAL_ROLES),
            team(BoardTeamId.DARK, DARK_IDS, DARK_ROLES)
        )
        assertThrows(IllegalArgumentException::class.java) {
            BoardRosterResolver(CharacterRegistry(), workerRegistry(ROLE_IDS), duplicateMember)
        }

        val duplicateRole = listOf(
            team(BoardTeamId.NORMAL, NORMAL_IDS, listOf(NORMAL_ROLES[0], NORMAL_ROLES[0], NORMAL_ROLES[2])),
            team(BoardTeamId.DARK, DARK_IDS, DARK_ROLES)
        )
        assertThrows(IllegalArgumentException::class.java) {
            BoardRosterResolver(CharacterRegistry(), workerRegistry(ROLE_IDS), duplicateRole)
        }
    }

    private fun resolver() = BoardRosterResolver(
        CharacterRegistry(), workerRegistry(ROLE_IDS), definitions()
    )

    private fun definitions() = listOf(
        team(BoardTeamId.NORMAL, NORMAL_IDS, NORMAL_ROLES),
        team(BoardTeamId.DARK, DARK_IDS, DARK_ROLES)
    )

    private fun team(team: BoardTeamId, ids: List<String>, roles: List<String>) =
        BoardTeamDefinition(team, ids.mapIndexed { index, id -> BoardMemberBinding(id, roles[index], index + 1) })

    private fun workerRegistry(roleIds: List<String>): SpecialistWorkerRegistry {
        val registry = SpecialistWorkerRegistry()
        roleIds.forEach { roleId ->
            val engine = AgentRoleSkillBindings.find(roleId)!!.requiredEngineId
            registry.register(FakeWorker(roleId, engine))
        }
        return registry
    }

    private class FakeWorker(
        override val roleId: String,
        override val requiredEngineId: String
    ) : SpecialistWorkerAdapter {
        override val adapterId: String = "test-adapter-$roleId"
        override val version: String = "test-1"
        override suspend fun execute(task: AgentTask): AgentWorkerResult =
            error("Test roster validation must not execute worker code.")
    }

    companion object {
        // These are unit-test fixtures only. They are never registered as product defaults.
        private val NORMAL_IDS = listOf("researcher", "historian", "creator")
        private val DARK_IDS = listOf("technologist", "strategist", "skeptic")
        private val NORMAL_ROLES = listOf("research_evidence", "documentary_architect", "workflow_orchestrator")
        private val DARK_ROLES = listOf("copyright_auditor", "independent_qa", "android_device_operator")
        private val ROLE_IDS = NORMAL_ROLES + DARK_ROLES
    }
}
