package com.deadshot.ai.core.agent

import com.deadshot.ai.core.skills.SkillRegistry
import com.deadshot.ai.core.skills.ProfessionalSkillCatalog
import com.deadshot.ai.core.skills.ProfessionalSkillReadinessPolicy
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import com.deadshot.ai.core.brain.BrainTask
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
        assertEquals(6, PersonalAgentCatalog.all.map { it.avatarAssetId }.distinct().size)
        assertEquals(6, PersonalAgentCatalog.all.map { it.avatarArchetype }.distinct().size)
        assertEquals(6, PersonalAgentCatalog.all.map { it.voiceCharacterId }.distinct().size)
        assertTrue(PersonalAgentCatalog.all.all { it.personality.isNotBlank() && it.boardroomStyle.isNotBlank() })
    }

    @Test fun darkAgentsRetainNormalAgentCapabilityFamilies() {
        val normal = PersonalAgentCatalog.forMode(PersonalAgentMode.NORMAL).map { it.id }.toSet()
        assertTrue(PersonalAgentCatalog.forMode(PersonalAgentMode.DARK).all { it.inheritedAgentIds.containsAll(normal) })
    }

    @Test fun allFiftyPersonalAgentSkillCardsHaveProfessionalProfiles() {
        val cards = PersonalAgentCatalog.all.flatMap { it.skillGroups }.flatMap { it.skills }
        assertEquals(51, cards.size)
        assertTrue(cards.all { !it.backendSkillId.isNullOrBlank() })
        cards.mapNotNull { it.backendSkillId }.forEach { id ->
            assertNotNull("Missing professional backend for " + id, ProfessionalSkillCatalog.find(id))
        }
    }

    @Test fun noUnregisteredSkillIsAdvertisedAsConnected() {
        val directory = PersonalAgentCatalog.Directory(SkillRegistry())
        assertEquals(PersonalAgentAvailability.NEEDS_ENGINE_SETUP, directory.availability(PersonalAgentCatalog.find("phantom")!!))
        assertTrue(directory.availableBackendSkillIds(PersonalAgentCatalog.find("phantom")!!).isEmpty())
        assertFalse(directory.isSkillConnected(
            PersonalAgentCatalog.find("pulse")!!.skillGroups.first().skills.first()
        ))
    }

    @Test fun darkAgentsReceiveOnlyTheirExplicitNormalSkillAllowlist() {
        val registeredIds = PersonalAgentCatalog.all
            .flatMap { it.skillGroups }.flatMap { it.skills }
            .mapNotNull { it.backendSkillId }.toSet() +
            setOf("mcp_tool_gateway", "github_repository", "browser_automation")
        val registry = SkillRegistry()
        registeredIds.forEach { id ->
            registry.register(object : com.deadshot.ai.core.skills.DeadshotSkill {
                override val id = id
                override val displayName = id
                override suspend fun execute(task: BrainTask): Result<String> = Result.success("ok")
            })
        }
        val directory = PersonalAgentCatalog.Directory(registry)
        val forge = PersonalAgentCatalog.find("forge")!!
        val phantom = PersonalAgentCatalog.find("phantom")!!
        val atlas = PersonalAgentCatalog.find("atlas")!!
        val forgeOwnIds = forge.skillGroups.flatMap { it.skills }.mapNotNull { it.backendSkillId }.toSet()
        val phantomOwnIds = phantom.skillGroups.flatMap { it.skills }.mapNotNull { it.backendSkillId }.toSet()
        val atlasOwnIds = atlas.skillGroups.flatMap { it.skills }.mapNotNull { it.backendSkillId }.toSet()
        val connectorRequiredIds = ProfessionalSkillReadinessPolicy.connectorRequiredIds
        assertEquals(
            ((forgeOwnIds + forge.inheritedBackendSkillIds) - connectorRequiredIds) + setOf("browser_automation"),
            directory.availableBackendSkillIds(forge)
        )
        assertEquals(
            ((phantomOwnIds + phantom.inheritedBackendSkillIds) - connectorRequiredIds) + setOf("browser_automation"),
            directory.availableBackendSkillIds(phantom)
        )
        assertEquals(
            ((atlasOwnIds + atlas.inheritedBackendSkillIds) - connectorRequiredIds) + setOf("browser_automation"),
            directory.availableBackendSkillIds(atlas)
        )
        assertTrue(PersonalAgentCatalog.forMode(PersonalAgentMode.NORMAL).all {
            it.inheritedAgentIds.isEmpty() && it.inheritedBackendSkillIds.isEmpty()
        })
        assertFalse(directory.availableBackendSkillIds(phantom).contains("youtube_channel_analyst"))
        assertFalse(directory.availableBackendSkillIds(phantom).contains("documentary_scriptwriter"))
    }

    @Test fun internalReadOnlyBrowserResearchIsSharedWithEveryPersonalAgent() {
        val registry = SkillRegistry()
        registry.register(object : com.deadshot.ai.core.skills.DeadshotSkill {
            override val id = "browser_automation"
            override val displayName = "Internal Browser Research"
            override suspend fun execute(task: BrainTask): Result<String> = Result.success("untrusted research result")
        })
        val directory = PersonalAgentCatalog.Directory(registry)
        PersonalAgentCatalog.all.forEach { profile ->
            assertTrue(
                "Browser research should be available to ${profile.displayName}",
                directory.availableBackendSkillIds(profile).contains("browser_automation")
            )
        }
    }

    @Test fun connectorBackendsAreNotReportedAsReadyWithoutAnApprovedLiveTool() {
        val nexa = PersonalAgentCatalog.find("nexa")!!
        val allNexaSkills = nexa.skillGroups.flatMap { it.skills }
        val registeredIds = allNexaSkills.mapNotNull { it.backendSkillId }.toSet()
        val registry = SkillRegistry()
        registeredIds.forEach { id ->
            registry.register(object : com.deadshot.ai.core.skills.DeadshotSkill {
                override val id = id
                override val displayName = id
                override suspend fun execute(task: BrainTask): Result<String> = Result.success("ok")
            })
        }
        val directory = PersonalAgentCatalog.Directory(registry)
        val communication = allNexaSkills.first { it.id == "calls-messages" }
        val android = allNexaSkills.first { it.id == "android-control" }
        val schedule = allNexaSkills.first { it.id == "schedule" }

        assertEquals(
            PersonalAgentSkillBackendType.ENGINE_REQUIRES_CONNECTOR_SETUP,
            directory.backendType(communication)
        )
        assertEquals(
            "MCP ENGINE · CONNECTOR SETUP REQUIRED",
            directory.backendLabel(communication)
        )
        assertEquals(
            PersonalAgentSkillBackendType.ENGINE_INTEGRATED_NOT_DEVICE_VERIFIED,
            directory.backendType(android)
        )
        assertEquals(
            PersonalAgentSkillBackendType.ENGINE_INTEGRATED_NOT_DEVICE_VERIFIED,
            directory.backendType(schedule)
        )
        assertEquals(
            PersonalAgentAvailability.PARTIALLY_CONNECTED,
            directory.availability(nexa)
        )
        val executableIds = directory.availableBackendSkillIds(nexa)
        assertTrue(executableIds.contains("android_device_operator"))
        assertTrue(executableIds.contains("personal_schedule_engine"))
        assertFalse(executableIds.contains("personal_communications_planner"))
        assertFalse(executableIds.contains("personal_file_operations_planner"))
    }

    @Test fun securitySkillsMapToBoundedNativeStaticAndEvidenceEngines() {
        val phantom = PersonalAgentCatalog.find("phantom")!!
        val skills = phantom.skillGroups.flatMap { it.skills }.associateBy { it.id }
        assertEquals("defensive_static_security_review", skills.getValue("vulnerability").backendSkillId)
        assertEquals("defensive_static_security_review", skills.getValue("web-mobile-security").backendSkillId)
        assertEquals("defensive_incident_evidence_triage", skills.getValue("forensics").backendSkillId)
        assertEquals("defensive_incident_evidence_triage", skills.getValue("incident").backendSkillId)
    }

    @Test fun darkAndNormalModesHaveDifferentDomainsAndVisualIdentities() {
        val normal = PersonalAgentCatalog.find("nexa")!!
        val dark = PersonalAgentCatalog.find("forge")!!
        assertNotEquals(normal.domain, dark.domain)
        assertNotEquals(normal.avatarAccentArgb, dark.avatarAccentArgb)
    }
}
