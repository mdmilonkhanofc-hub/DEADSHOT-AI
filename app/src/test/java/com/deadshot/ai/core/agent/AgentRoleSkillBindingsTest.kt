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
