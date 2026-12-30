package com.deadshot.ai.core.skills

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfessionalSkillReadinessPolicyTest {
    @Test fun allFortyTwoProfilesHaveAnExplicitRuntimeReadinessBoundary() {
        val profiles = ProfessionalSkillReadinessPolicy.applyAll()
        assertEquals(42, profiles.size)
        assertEquals(42, profiles.map { it.id }.distinct().size)
        assertEquals(25, profiles.count {
            it.readiness == SkillReadiness.INTEGRATED_NOT_DEVICE_VERIFIED
        })
        assertEquals(14, profiles.count {
            it.readiness == SkillReadiness.ENGINE_REQUIRES_CONNECTOR_SETUP
        })
        assertEquals(3, profiles.count {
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
