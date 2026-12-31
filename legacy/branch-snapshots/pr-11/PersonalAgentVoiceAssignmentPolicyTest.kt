package com.deadshot.ai.core.audio

import com.deadshot.ai.core.agent.PersonalAgentCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalAgentVoiceAssignmentPolicyTest {
    @Test fun policyCoversExactlyTheSixPersonalAgentVoiceProfiles() {
        val catalogIds = PersonalAgentCatalog.all.map { it.voiceCharacterId }.toSet()
        assertEquals(6, PersonalAgentVoiceAssignmentPolicy.characterIds.size)
        assertEquals(6, PersonalAgentVoiceAssignmentPolicy.characterIds.distinct().size)
        assertEquals(catalogIds, PersonalAgentVoiceAssignmentPolicy.characterIds.toSet())
    }

    @Test fun oneInstalledVoiceIdentityCannotBeAssignedToTwoAgents() {
        val assignments = mapOf("agent.nexa" to "bn_voice_1")
        assertFalse(
            PersonalAgentVoiceAssignmentPolicy.canAssign(
                "agent.muse", "bn_voice_1", assignments
            )
        )
        assertEquals(
            "agent.nexa",
            PersonalAgentVoiceAssignmentPolicy.conflictingAgentId(
                "agent.muse", "bn_voice_1", assignments
            )
        )
    }

    @Test fun anAgentCanKeepOrReplaceItsOwnVoiceIdentity() {
        val assignments = mapOf("agent.nexa" to "bn_voice_1")
        assertTrue(
            PersonalAgentVoiceAssignmentPolicy.canAssign(
                "agent.nexa", "bn_voice_1", assignments
            )
        )
        assertTrue(
            PersonalAgentVoiceAssignmentPolicy.canAssign(
                "agent.nexa", "bn_voice_2", assignments
            )
        )
    }


    @Test fun dynamicSpecialistVoiceIdsAreRecognizedAndRemainUnique() {
        val specialist = "agent.specialist.specialist-0123456789ab"
        assertTrue(PersonalAgentVoiceAssignmentPolicy.isPersonalAgent(specialist))
        val assignments = mapOf("agent.nexa" to "bn_voice_1")
        assertFalse(PersonalAgentVoiceAssignmentPolicy.canAssign(specialist, "bn_voice_1", assignments))
        assertTrue(PersonalAgentVoiceAssignmentPolicy.canAssign(specialist, "bn_voice_2", assignments))
    }

    @Test fun blankVoiceAndUnknownAgentCannotBeAssigned() {
        assertFalse(
            PersonalAgentVoiceAssignmentPolicy.canAssign(
                "agent.nexa", " ", emptyMap()
            )
        )
        assertFalse(
            PersonalAgentVoiceAssignmentPolicy.canAssign(
                "unknown.agent", "bn_voice_1", emptyMap()
            )
        )
        assertNull(
            PersonalAgentVoiceAssignmentPolicy.conflictingAgentId(
                "unknown.agent", "bn_voice_1", emptyMap()
            )
        )
    }
}
