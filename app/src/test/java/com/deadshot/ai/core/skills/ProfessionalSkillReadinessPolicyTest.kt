package com.deadshot.ai.core.skills

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfessionalSkillReadinessPolicyTest {
    @Test fun everyCatalogProfileHasAnExplicitRuntimeReadinessBoundary() {
        val profiles = ProfessionalSkillReadinessPolicy.applyAll()
        assertEquals(ProfessionalSkillCatalog.ids().size, profiles.size)
        assertEquals(ProfessionalSkillCatalog.ids().distinct().size, profiles.map { it.id }.distinct().size)
        assertEquals(ProfessionalSkillReadinessPolicy.engineIntegratedIds.size, profiles.count {
            it.readiness == SkillReadiness.INTEGRATED_NOT_DEVICE_VERIFIED
        })
        assertEquals(ProfessionalSkillReadinessPolicy.connectorRequiredIds.size, profiles.count {
            it.readiness == SkillReadiness.ENGINE_REQUIRES_CONNECTOR_SETUP
        })
        assertEquals(ProfessionalSkillReadinessPolicy.modelAssistedTextOnlyIds.size, profiles.count {
            it.readiness == SkillReadiness.MODEL_ASSISTED_TEXT_ONLY
        })
        assertEquals(0, profiles.count {
            it.readiness == SkillReadiness.VERIFIED_ON_TARGET_DEVICE
        })
        assertTrue(profiles.all {
            it.requiredEngines.isNotEmpty() &&
                it.expectedOutputs.isNotEmpty() &&
                it.qualityGates.isNotEmpty()
        })
    }

    @Test fun readinessSetsAreDisjointAndExhaustive() {
        val integrated = ProfessionalSkillReadinessPolicy.engineIntegratedIds
        val connectors = ProfessionalSkillReadinessPolicy.connectorRequiredIds
        val textOnly = ProfessionalSkillReadinessPolicy.modelAssistedTextOnlyIds
        assertTrue(integrated.intersect(connectors).isEmpty())
        assertTrue(integrated.intersect(textOnly).isEmpty())
        assertTrue(connectors.intersect(textOnly).isEmpty())
        assertEquals(ProfessionalSkillCatalog.ids().toSet(), integrated + connectors + textOnly)
    }

    @Test fun unclassifiedFutureProfilesRemainSpecifiedOnly() {
        val future = ProfessionalSkillProfile(
            id = "future.skill",
            displayName = "Future skill",
            mission = "Not integrated",
            requiredEngines = listOf("future-engine"),
            expectedOutputs = listOf("future-output"),
            qualityGates = listOf(SkillQualityGate("future-gate", "A future contract"))
        )
        assertEquals(SkillReadiness.SPECIFIED_ONLY, ProfessionalSkillReadinessPolicy.apply(future).readiness)
    }
}
