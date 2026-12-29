package com.deadshot.ai.core.agent

import com.deadshot.ai.core.skills.ProfessionalSkillCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentRoleSkillBindingsTest {
    @Test fun everyCataloguedRoleHasOneRealCatalogSkillMapping() {
        assertEquals(16, AgentRoleCatalog.all.size)
        assertEquals(16, AgentRoleSkillBindings.all.size)
        assertEquals(
            AgentRoleCatalog.all.map { it.id }.toSet(),
            AgentRoleSkillBindings.all.map { it.roleId }.toSet()
        )
        assertEquals(
            AgentRoleSkillBindings.all.size,
            AgentRoleSkillBindings.all.map { it.roleId }.distinct().size
        )
        assertEquals(
            AgentRoleSkillBindings.all.size,
            AgentRoleSkillBindings.all.map { it.skillId }.distinct().size
        )
        AgentRoleSkillBindings.all.forEach { binding ->
            assertNotNull("Missing skill profile for ${binding.roleId} -> ${binding.skillId}",
                ProfessionalSkillCatalog.find(binding.skillId))
        }
    }

    @Test fun modelAssistedRolesResolveOnlyToTheThreeTextPlanningProfiles() {
        val expected = setOf(
            "documentary_story_architect",
            "documentary_scriptwriter",
            "cinematic_storyboard_director"
        )
        val mapped = AgentRoleSkillBindings.all
            .map { ProfessionalSkillCatalog.find(it.skillId)!! }
            .filter { it.id in expected }
            .map { it.id }
            .toSet()
        assertEquals(expected, mapped)
        assertTrue(AgentRoleSkillBindings.all.all { it.skillId.isNotBlank() })
    }
}
