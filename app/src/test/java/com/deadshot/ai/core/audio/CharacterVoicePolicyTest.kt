package com.deadshot.ai.core.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CharacterVoicePolicyTest {
    private val boardIdentities = listOf(
        "normal", "dark", "normal_n1", "normal_n2", "normal_n3",
        "dark_d1", "dark_d2", "dark_d3"
    )

    @Test fun noOfflineVoiceProducesNoSelectionAndNegativeInventoryIsRejected() {
        CharacterVoicePolicy.requiredVoiceSlots().keys.forEach {
            assertNull(CharacterVoicePolicy.preferredVoiceIndex(it, 0))
        }
        assertThrows(IllegalArgumentException::class.java) {
            CharacterVoicePolicy.preferredVoiceIndex("normal", -1)
        }
    }

    @Test fun boardMembersNeverBorrowAnotherMembersVoiceSlot() {
        for (available in 1..7) {
            boardIdentities.forEach { id ->
                assertNull(CharacterVoicePolicy.preferredVoiceIndex(id, available))
            }
        }
        val indexes = boardIdentities.map { CharacterVoicePolicy.preferredVoiceIndex(it, 8) }
        assertEquals((0..7).toList(), indexes)
        assertEquals(indexes.size, indexes.distinct().size)
    }

    @Test fun allBuiltInCharactersHaveDistinctStableVoiceSlots() {
        val slots = CharacterVoicePolicy.requiredVoiceSlots()
        assertEquals(18, slots.size)
        assertEquals((0..17).toSet(), slots.values.toSet())
        repeat(20) {
            slots.forEach { (id, slot) ->
                assertEquals(slot, CharacterVoicePolicy.preferredVoiceIndex(id, 18))
            }
        }
    }

    @Test fun missingCharacterSlotsAndUnregisteredDynamicCharactersDoNotAlias() {
        val slots = CharacterVoicePolicy.requiredVoiceSlots()
        slots.forEach { (id, slot) ->
            assertNull(CharacterVoicePolicy.preferredVoiceIndex(id, slot))
        }
        assertNull(CharacterVoicePolicy.preferredVoiceIndex("specialist.custom", 32))
        assertNull(CharacterVoicePolicy.preferredVoiceIndex("dynamic.generated", 32))
    }

    @Test fun eachBoardMemberHasDistinctProsodyAsWellAsVoiceIdentity() {
        val profiles = boardIdentities.map(CharacterVoicePolicy::prosody)
        assertEquals(profiles.size, profiles.distinct().size)
        assertNotEquals(CharacterVoicePolicy.prosody("normal"), CharacterVoicePolicy.prosody("dark"))
    }

    @Test fun invalidCharacterIdsAreRejectedAndUnknownProfilesUseNeutralProsody() {
        assertThrows(IllegalArgumentException::class.java) {
            CharacterVoicePolicy.preferredVoiceIndex("Normal", 2)
        }
        assertThrows(IllegalArgumentException::class.java) {
            CharacterVoicePolicy.preferredVoiceIndex("../dark", 2)
        }
        assertEquals(CharacterVoiceProsody(1.00f, 1.00f), CharacterVoicePolicy.prosody("specialist.custom"))
    }

    @Test fun everyBuiltInProsodyRemainsWithinSafeAndroidTtsBounds() {
        CharacterVoicePolicy.requiredVoiceSlots().keys.forEach { id ->
            val prosody = CharacterVoicePolicy.prosody(id)
            assertTrue(prosody.pitch in 0.5f..2.0f)
            assertTrue(prosody.speechRate in 0.5f..2.0f)
        }
    }
}
