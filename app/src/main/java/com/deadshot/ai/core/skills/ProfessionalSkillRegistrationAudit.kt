package com.deadshot.ai.core.skills

/**
 * Fail-closed consistency check between the Professional Skill specification,
 * the runtime registry, Personal Agent cards and specialist-role bindings.
 *
 * This checks host wiring only. It does not claim that a remote connector is
 * configured, an external provider is authenticated, or a device engine passed
 * physical-device acceptance.
 */
data class ProfessionalSkillRegistrationAuditReport(
    val catalogProfileCount: Int,
    val registeredSkillCount: Int,
    val personalAgentSkillBindingCount: Int,
    val specialistSkillBindingCount: Int
)

object ProfessionalSkillRegistrationAudit {
    fun validate(
        profiles: List<ProfessionalSkillProfile>,
        registry: SkillRegistry,
        personalAgentSkillIds: Set<String>,
        specialistSkillIds: Set<String>
    ): ProfessionalSkillRegistrationAuditReport {
        val profileIds = profiles.map { it.id }
        check(profileIds.all { it.isNotBlank() }) {
            "Professional Skill catalog contains a blank profile ID."
        }
        check(profileIds.size == profileIds.toSet().size) {
            "Professional Skill catalog contains duplicate profile IDs."
        }

        val registeredIds = registry.all().map { it.id }
        check(registeredIds.size == registeredIds.toSet().size) {
            "Runtime Skill registry contains duplicate skill IDs."
        }
        val expected = profileIds.toSet()
        val registered = registeredIds.toSet()
        val missing = (expected - registered).sorted()
        val unexpected = (registered - expected).sorted()
        check(missing.isEmpty() && unexpected.isEmpty()) {
            buildString {
                append("Professional Skill registry does not exactly match its catalog.")
                if (missing.isNotEmpty()) append(" Missing: ").append(missing.joinToString())
                if (unexpected.isNotEmpty()) append(" Unexpected: ").append(unexpected.joinToString())
            }
        }

        val unknownAgentBindings = (personalAgentSkillIds - expected).sorted()
        check(unknownAgentBindings.isEmpty()) {
            "Personal Agent cards reference profiles absent from the catalog: " +
                unknownAgentBindings.joinToString()
        }
        val missingAgentSkills = (personalAgentSkillIds - registered).sorted()
        check(missingAgentSkills.isEmpty()) {
            "Personal Agent cards reference unregistered backend skills: " +
                missingAgentSkills.joinToString()
        }

        val unknownSpecialistBindings = (specialistSkillIds - expected).sorted()
        check(unknownSpecialistBindings.isEmpty()) {
            "Specialist roles reference profiles absent from the catalog: " +
                unknownSpecialistBindings.joinToString()
        }
        val missingSpecialistSkills = (specialistSkillIds - registered).sorted()
        check(missingSpecialistSkills.isEmpty()) {
            "Specialist roles reference unregistered backend skills: " +
                missingSpecialistSkills.joinToString()
        }

        return ProfessionalSkillRegistrationAuditReport(
            catalogProfileCount = expected.size,
            registeredSkillCount = registered.size,
            personalAgentSkillBindingCount = personalAgentSkillIds.size,
            specialistSkillBindingCount = specialistSkillIds.size
        )
    }
}
