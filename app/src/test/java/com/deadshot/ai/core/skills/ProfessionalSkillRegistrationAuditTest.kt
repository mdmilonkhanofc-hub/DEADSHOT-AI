package com.deadshot.ai.core.skills

import com.deadshot.ai.core.agent.AgentRoleSkillBindings
import com.deadshot.ai.core.agent.PersonalAgentCatalog
import com.deadshot.ai.core.brain.BrainTask
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ProfessionalSkillRegistrationAuditTest {
    @Test
    fun everyCatalogProfilePersonalAgentSkillAndSpecialistBindingResolves() {
        val profiles = ProfessionalSkillReadinessPolicy.applyAll()
        val registry = SkillRegistry()
        profiles.forEach { profile -> registry.register(FixtureSkill(profile.id)) }
        val personalAgentSkillIds = PersonalAgentCatalog.all
            .flatMap { it.skillGroups }
            .flatMap { it.skills }
            .mapNotNull { it.backendSkillId }
            .toSet()
        val specialistSkillIds = AgentRoleSkillBindings.all.map { it.skillId }.toSet()

        val report = ProfessionalSkillRegistrationAudit.validate(
            profiles = profiles,
            registry = registry,
            personalAgentSkillIds = personalAgentSkillIds,
            specialistSkillIds = specialistSkillIds
        )

        assertEquals(profiles.size, report.catalogProfileCount)
        assertEquals(profiles.size, report.registeredSkillCount)
        assertEquals(personalAgentSkillIds.size, report.personalAgentSkillBindingCount)
        assertEquals(specialistSkillIds.size, report.specialistSkillBindingCount)
    }

    @Test
    fun missingRuntimeProfileBlocksAudit() {
        val profiles = ProfessionalSkillCatalog.runtimeProfiles()
        val registry = SkillRegistry()
        profiles.drop(1).forEach { profile -> registry.register(FixtureSkill(profile.id)) }

        assertThrows(IllegalStateException::class.java) {
            ProfessionalSkillRegistrationAudit.validate(
                profiles = profiles,
                registry = registry,
                personalAgentSkillIds = emptySet(),
                specialistSkillIds = emptySet()
            )
        }
    }

    @Test
    fun danglingPersonalAgentOrSpecialistBindingBlocksAudit() {
        val profiles = ProfessionalSkillCatalog.runtimeProfiles()
        val registry = SkillRegistry()
        profiles.forEach { profile -> registry.register(FixtureSkill(profile.id)) }

        assertThrows(IllegalStateException::class.java) {
            ProfessionalSkillRegistrationAudit.validate(
                profiles, registry, setOf("missing_agent_backend"), emptySet()
            )
        }
        assertThrows(IllegalStateException::class.java) {
            ProfessionalSkillRegistrationAudit.validate(
                profiles, registry, emptySet(), setOf("missing_specialist_backend")
            )
        }
    }

    private class FixtureSkill(override val id: String) : DeadshotSkill {
        override val displayName: String = id
        override suspend fun execute(task: BrainTask): Result<String> = Result.success("fixture")
    }
}
