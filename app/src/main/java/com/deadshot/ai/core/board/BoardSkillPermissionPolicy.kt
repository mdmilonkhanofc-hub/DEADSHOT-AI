package com.deadshot.ai.core.board

/** Explicit separation for the Dark-only defensive specialist tools. */
object BoardSkillPermissionPolicy {
    private val darkOnlySkills = setOf(
        "defensive_threat_intelligence",
        "defensive_static_security_review",
        "dark_security_modules",
        "dark_advanced_coding",
        "defensive_incident_evidence_triage"
    )

    fun isAllowed(team: BoardTeamId, skillId: String): Boolean =
        team == BoardTeamId.DARK || skillId !in darkOnlySkills

    fun requireAllowed(team: BoardTeamId, skillId: String) {
        require(isAllowed(team, skillId)) {
            "Normal Board cannot invoke Dark-only defensive capability: $skillId"
        }
    }

    fun darkOnlySkillIds(): Set<String> = darkOnlySkills.toSet()
}
