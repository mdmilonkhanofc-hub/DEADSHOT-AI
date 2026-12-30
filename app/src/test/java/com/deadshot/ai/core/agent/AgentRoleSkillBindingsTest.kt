package com.deadshot.ai.core.agent

import com.deadshot.ai.core.skills.ProfessionalSkillCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentRoleSkillBindingsTest {
    @Test fun everyCataloguedRoleHasOneRealCatalogSkillMapping() {
        assertEquals(22, AgentRoleCatalog.all.size)
        assertEquals(22, AgentRoleSkillBindings.all.size)
        assertEquals(AgentRoleCatalog.all.map { it.id }.toSet(), AgentRoleSkillBindings.all.map { it.roleId }.toSet())
        assertEquals(AgentRoleSkillBindings.all.size, AgentRoleSkillBindings.all.map { it.roleId }.distinct().size)
        assertEquals(AgentRoleSkillBindings.all.size, AgentRoleSkillBindings.all.map { it.skillId }.distinct().size)
        AgentRoleSkillBindings.all.forEach { binding ->
            val role = requireNotNull(AgentRoleCatalog.find(binding.roleId))
            val profile = requireNotNull(ProfessionalSkillCatalog.find(binding.skillId))
            assertTrue("Missing engine mapping for ${binding.roleId}", role.requiredEngines.isNotEmpty())
            assertTrue("Missing skill engine contract for ${binding.skillId}", profile.requiredEngines.isNotEmpty())
            assertEquals(role.requiredEngines.first(), binding.requiredEngineId)
        }
    }

    @Test fun dynamicRoleAndSkillBindingCanBeAddedWithoutMutatingCoreContracts() {
        val coreRoleCount = AgentRoleCatalog.core.size
        val roleId = "dynamic.test_researcher"
        val role = AgentRoleDefinition(
            id = roleId,
            displayName = "Dynamic Test Researcher",
            domain = AgentDomain.RESEARCH,
            purpose = "Validate that future specialist roles can be registered safely.",
            requiredEngines = listOf("test-source-engine"),
            evidenceRequirements = listOf("test-receipt")
        )
        AgentRoleCatalog.registerDynamic(role)
        try {
            AgentRoleSkillBindings.registerDynamic(
                AgentRoleSkillBinding(roleId, "test_research_skill")
            )
            assertEquals(role, AgentRoleCatalog.find(roleId))
            assertEquals("test_research_skill", AgentRoleSkillBindings.find(roleId)?.skillId)
            assertEquals(coreRoleCount + 1, AgentRoleCatalog.all.size)
            assertEquals(coreRoleCount + 1, AgentRoleSkillBindings.all.size)
        } finally {
            AgentRoleSkillBindings.unregisterDynamic(roleId)
            AgentRoleCatalog.unregisterDynamic(roleId)
        }
        assertEquals(coreRoleCount, AgentRoleCatalog.all.size)
        assertEquals(coreRoleCount, AgentRoleSkillBindings.all.size)
    }

    @Test fun modelAssistedRolesResolveOnlyToTheThreeTextPlanningProfiles() {
        val expected = setOf("documentary_story_architect", "documentary_scriptwriter", "cinematic_storyboard_director")
        val mapped = AgentRoleSkillBindings.all.map { ProfessionalSkillCatalog.find(it.skillId)!! }
            .filter { it.id in expected }.map { it.id }.toSet()
        assertEquals(expected, mapped)
    }

    @Test fun DarkOnlySecurityProfilesAreRegistered() {
        assertTrue(ProfessionalSkillCatalog.find("defensive_threat_intelligence") != null)
        assertTrue(ProfessionalSkillCatalog.find("defensive_static_security_review") != null)
        assertTrue(ProfessionalSkillCatalog.find("dark_security_modules") != null)
        assertTrue(ProfessionalSkillCatalog.find("dark_advanced_coding") != null)
        assertTrue(ProfessionalSkillCatalog.find("defensive_incident_evidence_triage") != null)
    }
}
