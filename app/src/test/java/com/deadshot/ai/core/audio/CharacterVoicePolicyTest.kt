package com.deadshot.ai.core.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CharacterVoicePolicyTest {
    @Test
    fun normalAndDarkPreferDifferentInstalledVoiceSlotsWhenAvailable() {
        assertEquals(0, CharacterVoicePolicy.preferredVoiceIndex("normal", 2))
        assertEquals(1, CharacterVoicePolicy.preferredVoiceIndex("dark", 2))
        assertEquals(0, CharacterVoicePolicy.preferredVoiceIndex("NORMAL", 2))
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
    fun noInstalledOfflineVoiceReturnsNullAndNegativeCountIsRejected() {
        assertNull(CharacterVoicePolicy.preferredVoiceIndex("normal", 0))
        assertThrows(IllegalArgumentException::class.java) {
            CharacterVoicePolicy.preferredVoiceIndex("normal", -1)
        }
    }

    @Test
    fun characterProsodyIsBoundedAndNormalDarkAreDistinct() {
        val normal = CharacterVoicePolicy.prosody("normal")
        val dark = CharacterVoicePolicy.prosody("dark")

        assertNotEquals(normal, dark)
        listOf(normal, dark, CharacterVoicePolicy.prosody("verifier")).forEach {
            assertTrue(it.pitch in 0.85f..1.15f)
            assertTrue(it.speechRate in 0.85f..1.15f)
        }
    }

    @Test
    fun unknownCharacterUsesNeutralProsodyAndStableVoiceSlot() {
        assertEquals(
            CharacterVoiceProsody(1.00f, 1.00f),
            CharacterVoicePolicy.prosody("specialist.custom")
        )
        assertEquals(
            CharacterVoicePolicy.preferredVoiceIndex("specialist.custom", 7),
            CharacterVoicePolicy.preferredVoiceIndex("specialist.custom", 7)
        )
    }
}
