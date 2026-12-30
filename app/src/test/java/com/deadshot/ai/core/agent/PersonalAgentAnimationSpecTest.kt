package com.deadshot.ai.core.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalAgentAnimationSpecTest {
    @Test fun allSixAgentsHaveDistinctBoundedAnimationProfiles() {
        val profiles = PersonalAgentAnimationCatalog.all()
        assertEquals(6, profiles.size)
        assertEquals(6, profiles.map { it.agentId }.distinct().size)
        assertEquals(6, profiles.map { it.effect }.distinct().size)
        assertTrue(profiles.all { it.idleCycleMillis in 1_200L..12_000L })
        assertTrue(profiles.all { it.orbitCycleMillis in 1_000L..16_000L })
        assertTrue(profiles.all { it.speechCycleMillis in 160L..900L })
        assertTrue(profiles.all { it.particleCount in 2..8 })
    }

    @Test fun everyVisualProfileMatchesOneRegisteredMalePersonalAgent() {
        val agentIds = PersonalAgentCatalog.all.map { it.id }.toSet()
        assertEquals(agentIds, PersonalAgentAnimationCatalog.all().map { it.agentId }.toSet())
        assertTrue(PersonalAgentCatalog.all.all { it.genderPresentation == AgentGenderPresentation.MALE })
    }

    @Test fun roleProfilesUseDifferentMotionCadenceAndEffects() {
        val nexa = PersonalAgentAnimationCatalog.forAgent("nexa")
        val muse = PersonalAgentAnimationCatalog.forAgent("muse")
        val phantom = PersonalAgentAnimationCatalog.forAgent("phantom")
        assertNotEquals(nexa.effect, muse.effect)
        assertNotEquals(muse.effect, phantom.effect)
        assertNotEquals(nexa.orbitCycleMillis, phantom.orbitCycleMillis)
    }

    @Test fun unknownAgentGetsSafeDeterministicBoundedFallbackWithoutCreatingIdentity() {
        val first = PersonalAgentAnimationCatalog.forAgent("unknown")
        val second = PersonalAgentAnimationCatalog.forAgent("unknown")

        assertEquals("unknown", first.agentId)
        assertEquals(first, second)
        assertEquals(null, PersonalAgentAnimationCatalog.find("unknown"))
        assertTrue(first.idleCycleMillis in 1_200L..12_000L)
        assertTrue(first.orbitCycleMillis in 1_000L..16_000L)
        assertTrue(first.speechCycleMillis in 160L..900L)
        assertTrue(first.particleCount in 2..8)
        assertTrue(AgentVisualEffect.values().contains(first.effect))
        assertNotEquals(PersonalAgentAnimationCatalog.find("nexa")?.agentId, first.agentId)
    }
}
