package com.deadshot.ai.core.board

import com.deadshot.ai.core.agent.AgentRoleCatalog
import com.deadshot.ai.core.agent.AgentRoleSkillBindings
import com.deadshot.ai.core.agent.SpecialistWorkerRegistry
import com.deadshot.ai.core.character.CharacterProfile
import com.deadshot.ai.core.character.CharacterRegistry

enum class BoardTeamId { NORMAL, DARK }

data class BoardMemberBinding(
    val characterId: String,
    val roleId: String,
    val seatOrder: Int
) {
    init {
        require(characterId.matches(Regex("[a-z][a-z0-9._-]{1,63}")))
        require(roleId.isNotBlank())
        require(seatOrder in 1..BoardRosterResolver.REQUIRED_MEMBER_COUNT)
    }
}

data class BoardTeamDefinition(
    val teamId: BoardTeamId,
    val members: List<BoardMemberBinding>
)

data class ResolvedBoardMember(
    val teamId: BoardTeamId,
    val seatOrder: Int,
    val profile: CharacterProfile,
    val roleId: String,
    val skillId: String,
    val requiredEngineId: String,
    val adapterId: String,
    val adapterVersion: String
)

data class ResolvedBoardTeam(
    val teamId: BoardTeamId,
    val members: List<ResolvedBoardMember>
)

/**
 * Validates owner-supplied team definitions against the existing character and
 * specialist-worker registries. It deliberately contains no built-in member
 * names or guessed Normal/Dark role assignments.
 */
class BoardRosterResolver(
    private val characters: CharacterRegistry,
    private val workers: SpecialistWorkerRegistry,
    definitions: List<BoardTeamDefinition>
) {
    private val resolvedTeams: Map<BoardTeamId, ResolvedBoardTeam>

    init {
        require(definitions.map { it.teamId }.distinct().size == definitions.size) {
            "A Board team may be defined only once."
        }
        require(definitions.map { it.teamId }.toSet() == BoardTeamId.values().toSet()) {
            "Both Normal and Dark Board definitions are required."
        }

        val allMemberIds = definitions.flatMap { it.members }.map { it.characterId }
        require(allMemberIds.distinct().size == allMemberIds.size) {
            "A character may belong to only one Board seat."
        }
        require(allMemberIds.none { it == "normal" || it == "dark" }) {
            "Normal/Dark lead identities cannot be reused as their own specialist members."
        }

        resolvedTeams = definitions.associate { definition ->
            require(definition.members.size == REQUIRED_MEMBER_COUNT) {
                "${definition.teamId} Board requires exactly $REQUIRED_MEMBER_COUNT members."
            }
            require(definition.members.map { it.seatOrder }.toSet() == (1..REQUIRED_MEMBER_COUNT).toSet()) {
                "${definition.teamId} Board seats must be uniquely numbered 1..$REQUIRED_MEMBER_COUNT."
            }
            require(definition.members.map { it.roleId }.distinct().size == definition.members.size) {
                "${definition.teamId} Board cannot assign the same specialist role twice."
            }

            val members = definition.members.sortedBy { it.seatOrder }.map { binding ->
                val profile = requireNotNull(characters.find(binding.characterId)) {
                    "Board member character is not registered: ${binding.characterId}"
                }
                val role = requireNotNull(AgentRoleCatalog.find(binding.roleId)) {
                    "Board specialist role is not registered: ${binding.roleId}"
                }
                val skillBinding = requireNotNull(AgentRoleSkillBindings.find(binding.roleId)) {
                    "Board specialist role has no canonical skill binding: ${binding.roleId}"
                }
                val adapter = requireNotNull(workers.find(binding.roleId)) {
                    "Board specialist has no active worker adapter: ${binding.roleId}"
                }
                require(adapter.requiredEngineId == skillBinding.requiredEngineId) {
                    "Board role engine does not match its canonical role-to-skill binding: ${binding.roleId}"
                }
                ResolvedBoardMember(
                    teamId = definition.teamId,
                    seatOrder = binding.seatOrder,
                    profile = profile,
                    roleId = role.id,
                    skillId = skillBinding.skillId,
                    requiredEngineId = skillBinding.requiredEngineId,
                    adapterId = adapter.adapterId,
                    adapterVersion = adapter.version
                )
            }
            definition.teamId to ResolvedBoardTeam(definition.teamId, members)
        }
    }

    fun resolve(teamId: BoardTeamId): ResolvedBoardTeam =
        requireNotNull(resolvedTeams[teamId]) { "Board team is not configured: $teamId" }

    fun resolveAll(): List<ResolvedBoardTeam> =
        BoardTeamId.values().map(::resolve)

    companion object {
        const val REQUIRED_MEMBER_COUNT = 3
    }
}
