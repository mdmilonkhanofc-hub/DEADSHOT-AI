package com.deadshot.ai.core.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CharacterVoicePolicyTest {
    @Test fun noOfflineVoiceProducesNoFallbackSelection() {
        assertNull(CharacterVoicePolicy.preferredVoiceIndex("normal", 0))
        assertNull(CharacterVoicePolicy.preferredVoiceIndex("dark", 0))
    }

    @Test fun aSingleInstalledVoiceIsSharedHonestlyAcrossNormalAndDark() {
        assertEquals(0, CharacterVoicePolicy.preferredVoiceIndex("normal", 1))
        assertEquals(0, CharacterVoicePolicy.preferredVoiceIndex("dark", 1))
        assertNotEquals(
            CharacterVoicePolicy.prosody("normal"),
            CharacterVoicePolicy.prosody("dark")
        )
    }

    @Test fun multipleInstalledVoicesGiveNormalAndDarkStableDistinctPreferences() {
        assertEquals(0, CharacterVoicePolicy.preferredVoiceIndex("normal", 2))
        assertEquals(1, CharacterVoicePolicy.preferredVoiceIndex("dark", 2))
        repeat(20) {
            assertEquals(0, CharacterVoicePolicy.preferredVoiceIndex("normal", 2))
            assertEquals(1, CharacterVoicePolicy.preferredVoiceIndex("dark", 2))
        }
    }

    @Test fun everyBuiltInProsodyRemainsWithinSafeAndroidTtsBounds() {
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
