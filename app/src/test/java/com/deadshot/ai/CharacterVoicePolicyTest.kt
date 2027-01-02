package com.deadshot.ai

import com.deadshot.ai.core.audio.CharacterVoicePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class CharacterVoicePolicyTest {
    @Test fun exactlyEightReservedLogicalProfilesExist() {
        assertEquals(
            listOf("normal", "dark", "normal_n1", "normal_n2", "normal_n3", "dark_d1", "dark_d2", "dark_d3"),
            CharacterVoicePolicy.requiredVoiceSlots().keys.toList()
        )
        assertEquals(8, CharacterVoicePolicy.reservedVoiceSlotCount())
    }

    @Test fun everyProfileRemainsAvailableWithOneSystemVoice() {
        CharacterVoicePolicy.requiredVoiceSlots().keys.forEach { id ->
            assertEquals(0, CharacterVoicePolicy.preferredVoiceIndex(id, 1))
            assertNotNull(CharacterVoicePolicy.prosody(id))
        }
    }

    @Test fun profilesMapDeterministicallyAcrossSmallerInventories() {
        assertEquals(0, CharacterVoicePolicy.preferredVoiceIndex("normal", 3))
        assertEquals(1, CharacterVoicePolicy.preferredVoiceIndex("dark", 3))
        assertEquals(2, CharacterVoicePolicy.preferredVoiceIndex("normal_n1", 3))
        assertEquals(0, CharacterVoicePolicy.preferredVoiceIndex("normal_n2", 3))
        assertEquals(1, CharacterVoicePolicy.preferredVoiceIndex("normal_n3", 3))
        assertEquals(2, CharacterVoicePolicy.preferredVoiceIndex("dark_d1", 3))
    }

    @Test fun allEightProfilesHaveDistinctProsody() {
        val profiles = CharacterVoicePolicy.requiredVoiceSlots().keys.map {
            CharacterVoicePolicy.prosody(it)
        }.toSet()
        assertEquals(8, profiles.size)
    }

    @Test fun unknownCharacterCannotClaimReservedVoice() {
        assertEquals(null, CharacterVoicePolicy.preferredVoiceIndex("unknown", 8))
    }
}
