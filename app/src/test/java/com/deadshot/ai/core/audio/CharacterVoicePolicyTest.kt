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
        boardIdentities.forEach { assertNull(CharacterVoicePolicy.preferredVoiceIndex(it, 0)) }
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

    @Test fun eightOfflineVoicesGiveStableUniqueSlotsForAllBoardIdentities() {
        val expected = mapOf(
            "normal" to 0, "dark" to 1, "normal_n1" to 2, "normal_n2" to 3,
            "normal_n3" to 4, "dark_d1" to 5, "dark_d2" to 6, "dark_d3" to 7
        )
        repeat(20) {
            expected.forEach { (id, slot) ->
                assertEquals(slot, CharacterVoicePolicy.preferredVoiceIndex(id, 8))
            }
        }
    }

    @Test fun eachBoardMemberHasDistinctProsodyAsWellAsVoiceIdentity() {
        val profiles = boardIdentities.map(CharacterVoicePolicy::prosody)
        assertEquals(profiles.size, profiles.distinct().size)
        assertNotEquals(CharacterVoicePolicy.prosody("normal"), CharacterVoicePolicy.prosody("dark"))
    }

    @Test fun everySelectedGeneralVoiceIndexStaysWithinItsInventory() {
        for (count in 1..32) {
            listOf("researcher", "historian", "technologist", "strategist", "skeptic",
                "creator", "economist", "ethicist", "futurist", "verifier", "specialist.custom"
            ).forEach { character ->
                val index = CharacterVoicePolicy.preferredVoiceIndex(character, count)
                assertTrue(index in 0 until count)
            }
        }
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
        val ids = boardIdentities + listOf(
            "researcher", "historian", "technologist", "strategist", "skeptic",
            "creator", "economist", "ethicist", "futurist", "verifier"
        )
        ids.forEach { id ->
            val prosody = CharacterVoicePolicy.prosody(id)
            assertTrue(prosody.pitch in 0.5f..2.0f)
            assertTrue(prosody.speechRate in 0.5f..2.0f)
        }
    }
}
