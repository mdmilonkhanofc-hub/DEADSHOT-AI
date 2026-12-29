package com.deadshot.ai.core.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CharacterVoicePolicyTest {
    @Test
    fun noOfflineVoiceProducesNoFallbackSelection() {
        assertNull(CharacterVoicePolicy.preferredVoiceIndex("normal", 0))
        assertNull(CharacterVoicePolicy.preferredVoiceIndex("dark", 0))
        assertThrows(IllegalArgumentException::class.java) {
            CharacterVoicePolicy.preferredVoiceIndex("normal", -1)
        }
    }

    @Test
    fun aSingleInstalledVoiceIsSharedHonestlyAcrossNormalAndDark() {
        assertEquals(0, CharacterVoicePolicy.preferredVoiceIndex("normal", 1))
        assertEquals(0, CharacterVoicePolicy.preferredVoiceIndex("dark", 1))
        assertNotEquals(
            CharacterVoicePolicy.prosody("normal"),
            CharacterVoicePolicy.prosody("dark")
        )
    }

    @Test
    fun multipleInstalledVoicesGiveNormalAndDarkStableDistinctPreferences() {
        assertEquals(0, CharacterVoicePolicy.preferredVoiceIndex("normal", 2))
        assertEquals(1, CharacterVoicePolicy.preferredVoiceIndex("dark", 2))
        repeat(20) {
            assertEquals(0, CharacterVoicePolicy.preferredVoiceIndex("normal", 2))
            assertEquals(1, CharacterVoicePolicy.preferredVoiceIndex("dark", 2))
        }
    }

    @Test
    fun everySelectedVoiceIndexIsWithinTheInstalledOfflineVoiceList() {
        for (count in 1..32) {
            for (character in listOf(
                "normal", "dark", "researcher", "historian", "technologist",
                "strategist", "skeptic", "creator", "economist", "ethicist",
                "futurist", "verifier", "specialist.custom"
            )) {
                val index = CharacterVoicePolicy.preferredVoiceIndex(character, count)
                assertTrue(index in 0 until count)
            }
        }
    }

    @Test
    fun invalidCharacterIdsAreRejectedAndUnknownProfilesUseNeutralProsody() {
        assertThrows(IllegalArgumentException::class.java) {
            CharacterVoicePolicy.preferredVoiceIndex("Normal", 2)
        }
        assertThrows(IllegalArgumentException::class.java) {
            CharacterVoicePolicy.preferredVoiceIndex("../dark", 2)
        }
        assertEquals(
            CharacterVoiceProsody(1.00f, 1.00f),
            CharacterVoicePolicy.prosody("specialist.custom")
        )
        assertEquals(
            CharacterVoicePolicy.preferredVoiceIndex("specialist.custom", 7),
            CharacterVoicePolicy.preferredVoiceIndex("specialist.custom", 7)
        )
    }

    @Test
    fun everyBuiltInProsodyRemainsWithinSafeAndroidTtsBounds() {
        val ids = setOf(
            "normal", "dark", "researcher", "historian", "technologist", "strategist",
            "skeptic", "creator", "economist", "ethicist", "futurist", "verifier"
        )
        ids.forEach { id ->
            val prosody = CharacterVoicePolicy.prosody(id)
            assertTrue(prosody.pitch in 0.5f..2.0f)
            assertTrue(prosody.speechRate in 0.5f..2.0f)
        }
    }
}
