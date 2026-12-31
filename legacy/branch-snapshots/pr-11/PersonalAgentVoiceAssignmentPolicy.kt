package com.deadshot.ai.core.audio

/**
 * Pure policy for six one-to-one Personal Agent voice identities.
 *
 * The persisted Android voice name is an identity key, not proof of a distinct
 * human timbre or speaker gender. Those properties require owner audition.
 */
object PersonalAgentVoiceAssignmentPolicy {
    val characterIds: List<String> = listOf(
        "agent.nexa", "agent.muse", "agent.pulse",
        "agent.forge", "agent.phantom", "agent.atlas"
    )

    fun isPersonalAgent(characterId: String): Boolean =
        characterId in characterIds || characterId.startsWith("agent.specialist.")

    fun conflictingAgentId(
        characterId: String,
        voiceName: String,
        assignments: Map<String, String>
    ): String? {
        if (!isPersonalAgent(characterId) || voiceName.isBlank()) return null
        return assignments.entries.firstOrNull { (otherId, assignedVoice) ->
            otherId != characterId && isPersonalAgent(otherId) && assignedVoice == voiceName
        }?.key
    }

    fun canAssign(
        characterId: String,
        voiceName: String,
        assignments: Map<String, String>
    ): Boolean =
        isPersonalAgent(characterId) &&
            voiceName.isNotBlank() &&
            conflictingAgentId(characterId, voiceName, assignments) == null
}
