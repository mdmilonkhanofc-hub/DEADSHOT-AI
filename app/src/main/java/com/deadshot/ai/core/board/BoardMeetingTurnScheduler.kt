package com.deadshot.ai.core.board

/**
 * A single deterministic owner-chaired Board round. Each member appears once,
 * in canonical roster order, with only the role-fit skills assigned to that seat.
 */
data class BoardMemberTurnPlan(
    val memberCharacterId: String,
    val seatOrder: Int,
    val skills: List<BoardTaskFitSelection>
)

data class BoardMeetingTurnPlan(
    val agendaItem: BoardAgendaItem?,
    val members: List<BoardMemberTurnPlan>,
    val targetedMemberIds: Set<String>
) {
    val isEmpty: Boolean get() = members.isEmpty()
    val skillCount: Int get() = members.sumOf { it.skills.size }
}

/**
 * Deterministic chair/turn scheduler for Normal and Dark Boards.
 *
 * The Owner always submits the instruction first. This scheduler then orders
 * selected members by the session's canonical participant order and permits
 * an explicit N1/N2/N3 or D1/D2/D3 target to narrow dispatch. A target from the
 * other team invalidates the whole round rather than silently falling back to
 * another member. It never upgrades a role, crosses team boundaries or
 * auto-routes repository writes.
 */
object BoardMeetingTurnScheduler {
    private data class ExplicitTargets(
        val memberIds: Set<String>,
        val includesOtherTeam: Boolean
    ) {
        val wasSpecified: Boolean get() = memberIds.isNotEmpty()
    }

    private data class MemberAlias(
        val shortId: String,
        val characterId: String,
        val teamId: BoardTeamId
    )

    private val memberAliases = listOf(
        MemberAlias("N1", "normal_n1", BoardTeamId.NORMAL),
        MemberAlias("N2", "normal_n2", BoardTeamId.NORMAL),
        MemberAlias("N3", "normal_n3", BoardTeamId.NORMAL),
        MemberAlias("D1", "dark_d1", BoardTeamId.DARK),
        MemberAlias("D2", "dark_d2", BoardTeamId.DARK),
        MemberAlias("D3", "dark_d3", BoardTeamId.DARK)
    )

    fun plan(session: BoardMeetingSession, ownerInstruction: String): BoardMeetingTurnPlan {
        require(ownerInstruction.isNotBlank()) { "An owner instruction is required to schedule a Board round." }
        require(session.participantIds.size == BoardRosterResolver.REQUIRED_MEMBER_COUNT)
        val agenda = session.agenda.firstOrNull { it.id == session.activeAgendaItemId }
            ?: session.agenda.firstOrNull { it.id !in session.completedAgendaItemIds }
        val explicitTargets = parseExplicitTargets(session.teamId, ownerInstruction)
        val selected = if (explicitTargets.includesOtherTeam) {
            emptyList()
        } else {
            BoardTaskFitSelector.select(session.teamId, ownerInstruction)
                .filter { !explicitTargets.wasSpecified || it.memberCharacterId in explicitTargets.memberIds }
        }
        val order = session.participantIds.withIndex().associate { it.value to it.index }
        val groups = selected.groupBy { it.memberCharacterId }
            .mapNotNull { (memberId, skills) ->
                val seat = order[memberId] ?: return@mapNotNull null
                BoardMemberTurnPlan(
                    memberCharacterId = memberId,
                    seatOrder = seat,
                    skills = skills.sortedWith(
                        compareByDescending<BoardTaskFitSelection> { it.score }
                            .thenBy { it.roleId }
                    )
                )
            }
            .sortedBy { it.seatOrder }
        return BoardMeetingTurnPlan(agenda, groups, explicitTargets.memberIds)
    }

    private fun parseExplicitTargets(teamId: BoardTeamId, instruction: String): ExplicitTargets {
        val matched = memberAliases.filter { alias ->
            containsToken(instruction, alias.shortId) || containsToken(instruction, alias.characterId)
        }
        return ExplicitTargets(
            memberIds = matched.mapTo(linkedSetOf()) { it.characterId },
            includesOtherTeam = matched.any { it.teamId != teamId }
        )
    }

    private fun containsToken(text: String, token: String): Boolean =
        Regex("(?<![A-Za-z0-9_])" + Regex.escape(token) + "(?![A-Za-z0-9_])", RegexOption.IGNORE_CASE)
            .containsMatchIn(text)
}
