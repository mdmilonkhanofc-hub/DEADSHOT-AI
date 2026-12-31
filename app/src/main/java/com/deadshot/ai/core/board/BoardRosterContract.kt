package com.deadshot.ai.core.board

import com.deadshot.ai.core.agent.AgentRoleCatalog
import com.deadshot.ai.core.agent.AgentRoleSkillBindings
import com.deadshot.ai.core.agent.SpecialistWorkerRegistry
import com.deadshot.ai.core.character.CharacterProfile
import com.deadshot.ai.core.character.CharacterRegistry

enum class BoardTeamId { NORMAL, DARK }

data class BoardMemberBinding(
    val characterId: String,
    val roleIds: List<String>,
    val seatOrder: Int
) {
    init {
        require(characterId.matches(Regex("[a-z][a-z0-9._-]{1,63}")))
        require(roleIds.isNotEmpty() && roleIds.all(String::isNotBlank))
        require(roleIds.distinct().size == roleIds.size)
        require(seatOrder in 1..BoardRosterResolver.REQUIRED_MEMBER_COUNT)
    }
}

data class BoardTeamDefinition(val teamId: BoardTeamId, val members: List<BoardMemberBinding>)

data class ResolvedBoardRole(
    val roleId: String,
    val skillId: String,
    val requiredEngineId: String,
    val adapterId: String,
    val adapterVersion: String
)

data class ResolvedBoardMember(
    val teamId: BoardTeamId,
    val seatOrder: Int,
    val profile: CharacterProfile,
    val roles: List<ResolvedBoardRole>
)

data class ResolvedBoardTeam(val teamId: BoardTeamId, val members: List<ResolvedBoardMember>)

/** Current working 3+3 roster derived from owner requirements; not a recovered historical ID table. */
object BoardTeamCatalog {
    fun definitions(): List<BoardTeamDefinition> = listOf(
        BoardTeamDefinition(BoardTeamId.NORMAL, listOf(
            BoardMemberBinding("normal_n1", listOf(
                "research_evidence", "documentary_architect", "independent_qa",
                "project_archivist", "workflow_orchestrator"
            ), 1),
            BoardMemberBinding("normal_n2", listOf(
                "video_editor", "timeline_materializer", "timeline_editor", "sound_designer",
                "voice_director", "visual_director", "motion_graphics", "documentary_scriptwriter"
            ), 2),
            BoardMemberBinding("normal_n3", listOf(
                "youtube_strategist", "thumbnail_metadata", "copyright_auditor"
            ), 3)
        )),
        BoardTeamDefinition(BoardTeamId.DARK, listOf(
            BoardMemberBinding("dark_d1", listOf("cyber_intelligence"), 1),
            BoardMemberBinding("dark_d2", listOf("security_engineering", "security_module_analyst", "dark_code_engineer"), 2),
            BoardMemberBinding("dark_d3", listOf("forensics_defense"), 3)
        ))
    )
}

/**
 * Resolves the canonical teams only when every member, role, role-to-skill mapping
 * and active worker adapter exists. It never promotes a prompt or label to a worker.
 */
class BoardRosterResolver(
    private val characters: CharacterRegistry,
    private val workers: SpecialistWorkerRegistry,
    definitions: List<BoardTeamDefinition> = BoardTeamCatalog.definitions()
) {
    private val resolvedTeams: Map<BoardTeamId, ResolvedBoardTeam>

    init {
        require(definitions.map { it.teamId }.distinct().size == definitions.size) {
            "A Board team may be defined only once."
        }
        require(definitions.map { it.teamId }.toSet() == BoardTeamId.values().toSet()) {
            "Both Normal and Dark Board definitions are required."
        }
        val members = definitions.flatMap { it.members }
        val allIds = members.map { it.characterId }
        require(allIds.distinct().size == allIds.size) { "A character may belong to only one Board seat." }
        require(allIds.none { it == "normal" || it == "dark" }) {
            "Normal/Dark lead identities cannot be reused as their specialist members."
        }
        resolvedTeams = definitions.associate { definition ->
            require(definition.members.size == REQUIRED_MEMBER_COUNT) {
                "${definition.teamId} Board requires exactly $REQUIRED_MEMBER_COUNT members."
            }
            require(definition.members.map { it.seatOrder }.toSet() == (1..REQUIRED_MEMBER_COUNT).toSet()) {
                "${definition.teamId} Board seats must be uniquely numbered 1..$REQUIRED_MEMBER_COUNT."
            }
            val resolved = definition.members.sortedBy { it.seatOrder }.map { member ->
                val profile = requireNotNull(characters.find(member.characterId)) {
                    "Board member character is not registered: ${member.characterId}"
                }
                val roles = member.roleIds.map { roleId ->
                    val role = requireNotNull(AgentRoleCatalog.find(roleId)) {
                        "Board specialist role is not registered: $roleId"
                    }
                    val skill = requireNotNull(AgentRoleSkillBindings.find(roleId)) {
                        "Board specialist role has no canonical skill binding: $roleId"
                    }
                    val adapter = requireNotNull(workers.find(roleId)) {
                        "Board specialist has no active worker adapter: $roleId"
                    }
                    require(adapter.requiredEngineId == skill.requiredEngineId) {
                        "Board role engine does not match its canonical mapping: $roleId"
                    }
                    BoardSkillPermissionPolicy.requireAllowed(definition.teamId, skill.skillId)
                    ResolvedBoardRole(role.id, skill.skillId, skill.requiredEngineId, adapter.adapterId, adapter.version)
                }
                ResolvedBoardMember(definition.teamId, member.seatOrder, profile, roles)
            }
            definition.teamId to ResolvedBoardTeam(definition.teamId, resolved)
        }
    }

    fun resolve(teamId: BoardTeamId): ResolvedBoardTeam =
        requireNotNull(resolvedTeams[teamId]) { "Board team is not configured: $teamId" }

    fun resolveAll(): List<ResolvedBoardTeam> = BoardTeamId.values().map(::resolve)

    fun matchesPlaybackIdentity(
        teamId: BoardTeamId,
        characterId: String,
        speakerId: String,
        voiceProfileId: String
    ): Boolean = resolve(teamId).members.any { member ->
        member.profile.characterId == characterId &&
            member.profile.speakerId == speakerId &&
            member.profile.voiceProfileId == voiceProfileId
    }

    companion object { const val REQUIRED_MEMBER_COUNT = 3 }
}
