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
    private val agentIdentities = listOf(
        "agent_01", "agent_02", "agent_03", "agent_04", "agent_05", "agent_06"
    )

    @Test fun noOfflineVoiceProducesNoSelectionAndNegativeInventoryIsRejected() {
        (boardIdentities + agentIdentities).forEach { assertNull(CharacterVoicePolicy.preferredVoiceIndex(it, 0)) }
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
            "normal" to 0, "dark" to 1, "agent_01" to 2, "agent_02" to 3,
            "agent_03" to 4, "agent_04" to 5, "agent_05" to 6, "agent_06" to 7
        )
        assertEquals(8, CharacterVoicePolicy.requiredVoiceSlots().size)
        repeat(20) {
            expected.forEach { (id, slot) ->
                assertEquals(slot, CharacterVoicePolicy.preferredVoiceIndex(id, 8))
            }
        }
    }

    @Test fun legacyBoardSpeakerIdsReuseExactlyTheSixAgentVoiceSlots() {
        val canonical = agentIdentities.map { CharacterVoicePolicy.preferredVoiceIndex(it, 8) }
        val legacy = listOf("normal_n1", "normal_n2", "normal_n3", "dark_d1", "dark_d2", "dark_d3")
            .map { CharacterVoicePolicy.preferredVoiceIndex(it, 8) }
        assertEquals(canonical, legacy)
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
                assertTrue(index != null && index in 0 until count)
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
