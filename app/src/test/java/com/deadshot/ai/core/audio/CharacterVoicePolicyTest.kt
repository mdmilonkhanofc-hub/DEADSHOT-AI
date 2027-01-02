package com.deadshot.ai.core.audio

import com.deadshot.ai.core.character.CharacterRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CharacterVoicePolicyTest {
    private val eightVoiceIdentities = listOf(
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

    @Test fun partialInventoryEnablesOnlyEachIdentityReservedSlotAndNeverBorrows() {
        for (available in 0..7) {
            eightVoiceIdentities.forEachIndexed { slot, id ->
                val selected = CharacterVoicePolicy.preferredVoiceIndex(id, available)
                if (slot < available) assertEquals(slot, selected) else assertNull(selected)
            }
        }
        val indexes = boardIdentities.map { CharacterVoicePolicy.preferredVoiceIndex(it, 8) }
        assertEquals((0..7).toList(), indexes)
        assertEquals(indexes.size, indexes.distinct().size)
    }

    @Test fun exactlyTwoLeadsAndSixAgentsHaveEightStableVoiceSlots() {
        val slots = CharacterVoicePolicy.requiredVoiceSlots()
        assertEquals(8, slots.size)
        assertEquals((0..7).toSet(), slots.values.toSet())
        repeat(20) {
            slots.forEach { (id, slot) ->
                assertEquals(slot, CharacterVoicePolicy.preferredVoiceIndex(id, 8))
            }
        }
        assertEquals(8, CharacterVoicePolicy.reservedVoiceSlotCount())
        assertTrue(CharacterVoicePolicy.hasDedicatedVoiceSlot("normal"))
        assertTrue(CharacterVoicePolicy.hasDedicatedVoiceSlot("dark"))
        assertTrue(boardIdentities.drop(2).all(CharacterVoicePolicy::hasDedicatedVoiceSlot))
    }

    @Test fun theSixPersonalAgentsEachOwnExactlyOneOfTheSixAgentVoiceSlots() {
        val expectedAgentSlots = linkedMapOf(
            "normal_n1" to ("voice.bn-BD.normal.n1" to 2),
            "normal_n2" to ("voice.bn-BD.normal.n2" to 3),
            "normal_n3" to ("voice.bn-BD.normal.n3" to 4),
            "dark_d1" to ("voice.bn-BD.dark.d1" to 5),
            "dark_d2" to ("voice.bn-BD.dark.d2" to 6),
            "dark_d3" to ("voice.bn-BD.dark.d3" to 7)
        )
        val profiles = CharacterRegistry.builtIns().associateBy { it.characterId }
        assertEquals(6, expectedAgentSlots.size)
        expectedAgentSlots.forEach { (agentId, expected) ->
            val (voiceProfileId, slot) = expected
            val profile = requireNotNull(profiles[agentId])
            assertEquals(voiceProfileId, profile.voiceProfileId)
            assertEquals(slot, CharacterVoicePolicy.preferredVoiceIndex(agentId, 8))
            assertTrue(CharacterVoicePolicy.hasDedicatedVoiceSlot(agentId))
        }
        val allSlots = expectedAgentSlots.values.map { it.second } + listOf(0, 1)
        assertEquals((0..7).toSet(), allSlots.toSet())
        assertEquals(8, allSlots.distinct().size)
        assertEquals(0, CharacterVoicePolicy.preferredVoiceIndex("normal", 8))
        assertEquals(1, CharacterVoicePolicy.preferredVoiceIndex("dark", 8))
    }

    @Test fun debateOnlyProfilesReuseLeadVoicesWithoutClaimingAdditionalSlots() {
        assertNull(CharacterVoicePolicy.preferredVoiceIndex("researcher", 32))
        assertNull(CharacterVoicePolicy.preferredVoiceIndex("historian", 32))
        assertFalse(CharacterVoicePolicy.hasDedicatedVoiceSlot("researcher"))
        assertEquals("normal", CharacterVoicePolicy.voiceSlotOwnerCharacterId("researcher"))
        assertEquals("dark", CharacterVoicePolicy.voiceSlotOwnerCharacterId("skeptic"))
        assertEquals("voice.bn-BD.normal",
            CharacterVoicePolicy.voiceLockProfileId("researcher", "voice.bn-BD.researcher"))
        assertEquals("voice.bn-BD.dark",
            CharacterVoicePolicy.voiceLockProfileId("verifier", "voice.bn-BD.verifier"))
        assertFalse(CharacterVoicePolicy.isDynamicAgentCharacter("researcher"))
        assertTrue(CharacterVoicePolicy.isDynamicAgentCharacter("dynamic.generated"))
        assertNull(CharacterVoicePolicy.voiceSlotOwnerCharacterId("dynamic.generated"))
        assertNull(CharacterVoicePolicy.preferredVoiceIndex("dynamic.generated", 32))
    }

    @Test fun eachReservedVoiceIdentityHasDistinctProsody() {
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

    @Test fun everyReservedAgentAndLeadProsodyRemainsWithinSafeAndroidTtsBounds() {
        CharacterVoicePolicy.requiredVoiceSlots().keys.forEach { id ->
            val prosody = CharacterVoicePolicy.prosody(id)
            assertTrue(prosody.pitch in 0.5f..2.0f)
            assertTrue(prosody.speechRate in 0.5f..2.0f)
        }
    }
}
