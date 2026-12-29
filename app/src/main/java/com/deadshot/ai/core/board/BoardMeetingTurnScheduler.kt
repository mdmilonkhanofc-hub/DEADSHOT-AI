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
 * selected members by the session's canonical participant order and permits an
 * explicit N1/N2/N3 or D1/D2/D3 target to narrow dispatch. It never upgrades
 * a role, crosses team boundaries or auto-routes repository writes.
 */
object BoardMeetingTurnScheduler {
    fun plan(session: BoardMeetingSession, ownerInstruction: String): BoardMeetingTurnPlan {
        require(ownerInstruction.isNotBlank()) { "An owner instruction is required to schedule a Board round." }
        require(session.participantIds.size == BoardRosterResolver.REQUIRED_MEMBER_COUNT)
        val agenda = session.agenda.firstOrNull { it.id == session.activeAgendaItemId }
            ?: session.agenda.firstOrNull { it.id !in session.completedAgendaItemIds }
        val targets = parseExplicitTargets(session.teamId, ownerInstruction)
        val selected = BoardTaskFitSelector.select(session.teamId, ownerInstruction)
            .filter { targets.isEmpty() || it.memberCharacterId in targets }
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
        return BoardMeetingTurnPlan(agenda, groups, targets)
    }

    private fun parseExplicitTargets(teamId: BoardTeamId, instruction: String): Set<String> {
        val aliases = when (teamId) {
            BoardTeamId.NORMAL -> listOf("N1" to "normal_n1", "N2" to "normal_n2", "N3" to "normal_n3")
            BoardTeamId.DARK -> listOf("D1" to "dark_d1", "D2" to "dark_d2", "D3" to "dark_d3")
        }
        val matched = aliases.filter { (short, full) ->
            containsToken(instruction, short) || containsToken(instruction, full)
        }.map { it.second }.toSet()
        return matched
    }

    private fun containsToken(text: String, token: String): Boolean =
        Regex("(?<![A-Za-z0-9_])" + Regex.escape(token) + "(?![A-Za-z0-9_])", RegexOption.IGNORE_CASE)
            .containsMatchIn(text)
}
