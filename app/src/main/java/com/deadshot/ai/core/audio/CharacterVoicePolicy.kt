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

/**
 * Exactly eight offline Bangla voice identities are reserved: six Personal Agent voices
 * plus the Normal and Dark lead-character voices. Board surfaces reuse the active Agent
 * or Character identity and never reserve additional voice slots. Specialist/debate profiles
 * share an existing lead voice; they do not create or claim extra identities.
 */
object CharacterVoicePolicy {
    private val requiredDistinctSlots = linkedMapOf(
        "normal" to 0,
        "dark" to 1,
        "normal_n1" to 2,
        "normal_n2" to 3,
        "normal_n3" to 4,
        "dark_d1" to 5,
        "dark_d2" to 6,
        "dark_d3" to 7
    )

    // Debate-only expert profiles share one of the two lead timbres. They do
    // not reserve extra voices and never take a voice assigned to one of the six Personal Agents.
    private val sharedLeadVoiceOwners = mapOf(
        "researcher" to "normal",
        "historian" to "normal",
        "technologist" to "normal",
        "strategist" to "normal",
        "skeptic" to "dark",
        "creator" to "normal",
        "economist" to "normal",
        "ethicist" to "normal",
        "futurist" to "normal",
        "verifier" to "dark"
    )

    fun preferredVoiceIndex(characterId: String, availableVoiceCount: Int): Int? {
        require(availableVoiceCount >= 0) { "Available offline voice count cannot be negative." }
        require(characterId.matches(Regex("[a-z][a-z0-9._-]{1,63}"))) {
            "Character ID is invalid."
        }
        // Each identity may use only its own reserved index. Partial inventories
        // can therefore serve Normal/Dark or the installed subset of Agents without
        // borrowing another identity's voice.
        val reservedIndex = requiredDistinctSlots[characterId] ?: return null
        return reservedIndex.takeIf { it < availableVoiceCount }
    }

    fun prosody(characterId: String): CharacterVoiceProsody = when (characterId) {
        "normal" -> CharacterVoiceProsody(1.00f, 1.00f)
        "dark" -> CharacterVoiceProsody(0.88f, 0.94f)
        "normal_n1" -> CharacterVoiceProsody(1.02f, 0.98f)
        "normal_n2" -> CharacterVoiceProsody(0.98f, 1.02f)
        "normal_n3" -> CharacterVoiceProsody(1.12f, 1.04f)
        "dark_d1" -> CharacterVoiceProsody(0.89f, 0.92f)
        "dark_d2" -> CharacterVoiceProsody(0.96f, 0.97f)
        "dark_d3" -> CharacterVoiceProsody(0.91f, 0.87f)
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

    fun hasDedicatedVoiceSlot(characterId: String): Boolean =
        characterId in requiredDistinctSlots

    fun voiceSlotOwnerCharacterId(characterId: String): String? =
        characterId.takeIf { it in requiredDistinctSlots } ?: sharedLeadVoiceOwners[characterId]

    fun voiceLockProfileId(characterId: String, requestedProfileId: String): String =
        when (sharedLeadVoiceOwners[characterId]) {
            "normal" -> "voice.bn-BD.normal"
            "dark" -> "voice.bn-BD.dark"
            else -> requestedProfileId
        }

    fun isDynamicAgentCharacter(characterId: String): Boolean =
        characterId.startsWith("dynamic.")

    fun reservedVoiceSlotCount(): Int = requiredDistinctSlots.size

    fun requiredVoiceSlots(): Map<String, Int> = requiredDistinctSlots.toMap()
}
