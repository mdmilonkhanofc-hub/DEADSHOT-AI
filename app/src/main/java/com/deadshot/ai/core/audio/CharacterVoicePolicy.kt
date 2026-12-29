package com.deadshot.ai.core.audio

import java.util.Locale

/**
 * Stable character-to-offline-voice preferences and bounded speaking style.
 *
 * Voice indices are chosen only from the installed, offline voices supplied by
 * AndroidSpeechOutput. A persona never causes a network voice to be selected.
 * If the device has only one compatible voice, characters share that timbre;
 * their modest prosody differences do not imply separate voice models.
 */
data class CharacterVoiceProsody(
    val pitch: Float,
    val speechRate: Float
) {
    init {
        require(pitch in MIN_PITCH..MAX_PITCH) { "Character voice pitch is outside the supported range." }
        require(speechRate in MIN_SPEECH_RATE..MAX_SPEECH_RATE) {
            "Character voice speech rate is outside the supported range."
        }
    }

    private companion object {
        const val MIN_PITCH = 0.85f
        const val MAX_PITCH = 1.15f
        const val MIN_SPEECH_RATE = 0.85f
        const val MAX_SPEECH_RATE = 1.15f
    }
}

object CharacterVoicePolicy {
    private val preferredSlots = mapOf(
        "normal" to 0,
        "dark" to 1,
        "researcher" to 2,
        "historian" to 3,
        "technologist" to 4,
        "strategist" to 5,
        "skeptic" to 6,
        "creator" to 7,
        "economist" to 8,
        "ethicist" to 9,
        "futurist" to 10,
        "verifier" to 11
    )

    private val prosodyByCharacter = mapOf(
        "normal" to CharacterVoiceProsody(1.02f, 1.00f),
        "dark" to CharacterVoiceProsody(0.94f, 0.94f),
        "researcher" to CharacterVoiceProsody(1.00f, 0.98f),
        "historian" to CharacterVoiceProsody(0.96f, 0.94f),
        "technologist" to CharacterVoiceProsody(1.06f, 1.02f),
        "strategist" to CharacterVoiceProsody(0.99f, 0.96f),
        "skeptic" to CharacterVoiceProsody(0.97f, 1.00f),
        "creator" to CharacterVoiceProsody(1.08f, 1.04f),
        "economist" to CharacterVoiceProsody(1.00f, 0.95f),
        "ethicist" to CharacterVoiceProsody(1.02f, 0.97f),
        "futurist" to CharacterVoiceProsody(1.05f, 0.96f),
        "verifier" to CharacterVoiceProsody(0.98f, 0.93f)
    )

    /**
     * Returns a valid index into the currently installed offline voice list.
     * A zero-sized list has no selectable voice and returns null.
     */
    fun preferredVoiceIndex(characterId: String, availableVoiceCount: Int): Int? {
        require(availableVoiceCount >= 0) { "Available voice count cannot be negative." }
        if (availableVoiceCount == 0) return null

        val normalizedId = characterId.trim().lowercase(Locale.ROOT)
        require(normalizedId.isNotEmpty()) { "Character ID cannot be blank." }
        val preferredSlot = preferredSlots[normalizedId]
            ?: (normalizedId.hashCode() and Int.MAX_VALUE)
        return preferredSlot % availableVoiceCount
    }

    /** Returns bounded per-character prosody; unknown profiles use a neutral style. */
    fun prosody(characterId: String): CharacterVoiceProsody =
        prosodyByCharacter[characterId.trim().lowercase(Locale.ROOT)]
            ?: CharacterVoiceProsody(1.00f, 1.00f)
}
