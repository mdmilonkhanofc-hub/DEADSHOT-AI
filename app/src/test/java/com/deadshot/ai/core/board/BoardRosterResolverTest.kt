package com.deadshot.ai.core.board

import com.deadshot.ai.core.agent.AgentRoleSkillBindings
import com.deadshot.ai.core.agent.AgentTask
import com.deadshot.ai.core.agent.AgentWorkerResult
import com.deadshot.ai.core.agent.SpecialistWorkerAdapter
import com.deadshot.ai.core.agent.SpecialistWorkerRegistry
import com.deadshot.ai.core.character.CharacterRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardRosterResolverTest {
    @Test fun resolvesTheCanonicalThreeMemberNormalAndDarkBoards() {
        val resolver = resolver()
        val normal = resolver.resolve(BoardTeamId.NORMAL)
        val dark = resolver.resolve(BoardTeamId.DARK)

        assertEquals(listOf("normal_n1", "normal_n2", "normal_n3"), normal.members.map { it.profile.characterId })
        assertEquals(listOf("dark_d1", "dark_d2", "dark_d3"), dark.members.map { it.profile.characterId })
        assertEquals(3, normal.members.size)
        assertEquals(3, dark.members.size)
        assertTrue(normal.members.all { it.roles.isNotEmpty() })
        assertTrue(dark.members.all { it.roles.isNotEmpty() })
        assertTrue((normal.members + dark.members).all { member ->
            member.profile.speakerId.isNotBlank() && member.profile.voiceProfileId.isNotBlank() &&
                member.roles.all { it.skillId.isNotBlank() && it.adapterId.isNotBlank() }
        })
    }

    @Test fun rejectsMissingTeamDefinition() {
        assertThrows(IllegalArgumentException::class.java) {
            BoardRosterResolver(CharacterRegistry(), workerRegistry(ALL_ROLES),
                listOf(BoardTeamCatalog.definitions().first()))
        }
    }

    @Test fun rejectsUnknownCharacterAndUnregisteredRole() {
        val base = BoardTeamCatalog.definitions()
        val badCharacter = base.map { team ->
            if (team.teamId == BoardTeamId.NORMAL) team.copy(members = team.members.toMutableList().also {
                it[0] = it[0].copy(characterId = "missing.member")
            }) else team
        }
        assertThrows(IllegalArgumentException::class.java) {
            BoardRosterResolver(CharacterRegistry(), workerRegistry(ALL_ROLES), badCharacter)
        }
        val badRole = base.map { team ->
            if (team.teamId == BoardTeamId.DARK) team.copy(members = team.members.toMutableList().also {
                it[0] = it[0].copy(roleIds = listOf("unknown_role"))
            }) else team
        }
        assertThrows(IllegalArgumentException::class.java) {
            BoardRosterResolver(CharacterRegistry(), workerRegistry(ALL_ROLES), badRole)
        }
    }

    @Test fun rejectsAnyMemberWhoseWorkerAdapterIsNotRegistered() {
        assertThrows(IllegalArgumentException::class.java) {
            BoardRosterResolver(CharacterRegistry(), workerRegistry(ALL_ROLES.dropLast(1)))
        }
    }

    @Test fun rejectsDuplicateMembersAndMalformedRoleLists() {
        val base = BoardTeamCatalog.definitions()
        val duplicateMember = base.map { team ->
            if (team.teamId == BoardTeamId.NORMAL) team.copy(members = team.members.toMutableList().also {
                it[1] = it[1].copy(characterId = it[0].characterId)
            }) else team
        }
        assertThrows(IllegalArgumentException::class.java) {
            BoardRosterResolver(CharacterRegistry(), workerRegistry(ALL_ROLES), duplicateMember)
        }
        assertThrows(IllegalArgumentException::class.java) {
            BoardMemberBinding("normal_n1", listOf("research_evidence", "research_evidence"), 1)
        }
    }

    @Test fun NormalBoardCannotInvokeAnyDarkOnlyDefensiveSkill() {
        BoardSkillPermissionPolicy.darkOnlySkillIds().forEach {
            assertThrows(IllegalArgumentException::class.java) {
                BoardSkillPermissionPolicy.requireAllowed(BoardTeamId.NORMAL, it)
            }
            BoardSkillPermissionPolicy.requireAllowed(BoardTeamId.DARK, it)
        }
    }

    private fun resolver() = BoardRosterResolver(CharacterRegistry(), workerRegistry(ALL_ROLES))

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
        override val adapterId = "test-adapter-$roleId"
        override val version = "test-1"
        override suspend fun execute(task: AgentTask): AgentWorkerResult =
            error("Roster validation must not execute worker code.")
    }

    companion object {
        private val ALL_ROLES = BoardTeamCatalog.definitions().flatMap { team ->
            team.members.flatMap { it.roleIds }
        }.distinct()
    }
}
