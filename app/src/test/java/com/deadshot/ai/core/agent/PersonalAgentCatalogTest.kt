package com.deadshot.ai.core.agent

import com.deadshot.ai.core.skills.SkillRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalAgentCatalogTest {
    @Test fun exposesExactlyThreeNormalAndThreeDarkAgents() {
        assertEquals(6, PersonalAgentCatalog.all.size)
        assertEquals(3, PersonalAgentCatalog.forMode(PersonalAgentMode.NORMAL).size)
        assertEquals(3, PersonalAgentCatalog.forMode(PersonalAgentMode.DARK).size)
        assertEquals(6, PersonalAgentCatalog.all.map { it.id }.distinct().size)
        assertEquals(setOf("nexa", "muse", "pulse", "forge", "phantom", "atlas"), PersonalAgentCatalog.all.map { it.id }.toSet())
    }

    @Test fun everyAgentHasMultipleRelatedSkillGroupsAndDistinctIdentity() {
        assertTrue(PersonalAgentCatalog.all.all { it.skillGroups.size >= 2 })
        assertEquals(6, PersonalAgentCatalog.all.map { it.displayName }.distinct().size)
        assertEquals(6, PersonalAgentCatalog.all.map { it.avatarMonogram }.distinct().size)
        assertEquals(6, PersonalAgentCatalog.all.map { it.voiceCharacterId }.distinct().size.let { it.coerceAtMost(6) })
        assertTrue(PersonalAgentCatalog.all.all { it.personality.isNotBlank() && it.boardroomStyle.isNotBlank() })
    }

    @Test fun darkAgentsRetainNormalAgentCapabilityFamilies() {
        val normal = PersonalAgentCatalog.forMode(PersonalAgentMode.NORMAL).map { it.id }.toSet()
        assertTrue(PersonalAgentCatalog.forMode(PersonalAgentMode.DARK).all { it.inheritedAgentIds.containsAll(normal) })
    }

    @Test fun noUnregisteredSkillIsAdvertisedAsConnected() {
        val directory = PersonalAgentCatalog.Directory(SkillRegistry())
        assertEquals(PersonalAgentAvailability.NEEDS_ENGINE_SETUP, directory.availability(PersonalAgentCatalog.find("phantom")!!))
        assertTrue(directory.availableBackendSkillIds(PersonalAgentCatalog.find("phantom")!!).isEmpty())
        assertFalse(directory.isSkillConnected(
            PersonalAgentCatalog.find("pulse")!!.skillGroups.first().skills.first()
        ))
    }

    @Test fun darkAndNormalModesHaveDifferentDomainsAndVisualIdentities() {
        val normal = PersonalAgentCatalog.find("nexa")!!
        val dark = PersonalAgentCatalog.find("forge")!!
        assertNotEquals(normal.domain, dark.domain)
        assertNotEquals(normal.avatarAccentArgb, dark.avatarAccentArgb)
    }
}
