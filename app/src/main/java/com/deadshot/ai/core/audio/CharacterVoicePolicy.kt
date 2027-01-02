package com.deadshot.ai.core.audio

/** A bounded, explicit voice-prosody profile; prosody does not itself prove a new timbre. */
data class CharacterVoiceProsody(
    val pitch: Float,
    val speechRate: Float
) {
    init {
        require(pitch in 0.5f..2.0f && speechRate in 0.5f..2.0f)
    }
}

object CharacterVoicePolicy {
    /**
     * The eight core identities have fixed voice slots. A slot that is not present
     * on the installed offline TTS inventory returns null; it must never alias a
     * different team member. Remaining general-purpose Debate profiles may use
     * deterministic fallback selection outside the eight-member Board contract.
     */
    /** Exactly eight canonical voice identities: two Characters and six Agents. */
    private val requiredDistinctSlots = linkedMapOf(
        "normal" to 0,
        "dark" to 1,
        "agent_01" to 2,
        "agent_02" to 3,
        "agent_03" to 4,
        "agent_04" to 5,
        "agent_05" to 6,
        "agent_06" to 7
    )

    /** Backward-compatible Board speaker IDs resolve to the same six Agent slots. */
    private val legacyAgentAliases = mapOf(
        "normal_n1" to "agent_01",
        "normal_n2" to "agent_02",
        "normal_n3" to "agent_03",
        "dark_d1" to "agent_04",
        "dark_d2" to "agent_05",
        "dark_d3" to "agent_06"
    )

    fun preferredVoiceIndex(characterId: String, availableVoiceCount: Int): Int? {
        require(availableVoiceCount >= 0) { "Available offline voice count cannot be negative." }
        require(characterId.matches(Regex("[a-z][a-z0-9._-]{1,63}"))) {
            "Character ID is invalid."
        }
        if (availableVoiceCount == 0) return null
        val canonicalId = legacyAgentAliases[characterId] ?: characterId
        val requiredSlot = requiredDistinctSlots[canonicalId]
        if (requiredSlot != null) return requiredSlot.takeIf { availableVoiceCount >= requiredDistinctSlots.size }
        return Math.floorMod(characterId.hashCode(), availableVoiceCount)
    }

    fun prosody(characterId: String): CharacterVoiceProsody = when (characterId) {
        "normal" -> CharacterVoiceProsody(1.00f, 1.00f)
        "dark" -> CharacterVoiceProsody(0.88f, 0.94f)
        "normal_n1", "agent_01" -> CharacterVoiceProsody(1.02f, 0.98f)
        "normal_n2", "agent_02" -> CharacterVoiceProsody(0.98f, 1.02f)
        "normal_n3", "agent_03" -> CharacterVoiceProsody(1.12f, 1.04f)
        "dark_d1", "agent_04" -> CharacterVoiceProsody(0.89f, 0.92f)
        "dark_d2", "agent_05" -> CharacterVoiceProsody(0.96f, 0.97f)
        "dark_d3", "agent_06" -> CharacterVoiceProsody(0.91f, 0.87f)
        "researcher" -> CharacterVoiceProsody(1.03f, 0.95f)
        "historian" -> CharacterVoiceProsody(0.94f, 0.90f)
        "technologist" -> CharacterVoiceProsody(1.08f, 1.01f)
        "strategist" -> CharacterVoiceProsody(0.99f, 0.97f)
        "skeptic" -> CharacterVoiceProsody(1.09f, 1.02f)
        "creator" -> CharacterVoiceProsody(1.12f, 1.05f)
        "economist" -> CharacterVoiceProsody(0.97f, 0.95f)
        "ethicist" -> CharacterVoiceProsody(1.02f, 0.92f)
        "futurist" -> CharacterVoiceProsody(1.14f, 1.04f)
        "verifier" -> CharacterVoiceProsody(0.90f, 0.88f)
        else -> CharacterVoiceProsody(1.00f, 1.00f)
    }

    fun requiredVoiceSlots(): Map<String, Int> = requiredDistinctSlots.toMap()
}
