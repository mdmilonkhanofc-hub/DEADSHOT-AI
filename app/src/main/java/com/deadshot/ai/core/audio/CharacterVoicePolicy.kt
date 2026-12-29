package com.deadshot.ai.core.audio

/** A bounded, explicit voice-prosody profile; pitch/rate do not imply a new timbre. */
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
     * Selects a stable preferred index. If the installed offline inventory is
     * smaller than the persona set, multiple characters intentionally share a
     * base voice; callers must report the actual selected voice name.
     */
    fun preferredVoiceIndex(characterId: String, availableVoiceCount: Int): Int? {
        require(availableVoiceCount >= 0) { "Available offline voice count cannot be negative." }
        if (availableVoiceCount == 0) return null
        require(characterId.matches(Regex("[a-z][a-z0-9._-]{1,63}"))) {
            "Character ID is invalid."
        }
        return when (characterId) {
            "normal" -> 0
            "dark" -> 1
            else -> Math.floorMod(characterId.hashCode(), availableVoiceCount)
        }.coerceAtMost(availableVoiceCount - 1)
    }

    fun prosody(characterId: String): CharacterVoiceProsody = when (characterId) {
        "normal" -> CharacterVoiceProsody(1.00f, 1.00f)
        "dark" -> CharacterVoiceProsody(0.91f, 0.94f)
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
}
