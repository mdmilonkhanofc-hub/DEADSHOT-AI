package com.deadshot.ai.core.skills

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfessionalSkillReadinessPolicyTest {
    @Test fun allFortySixProfilesHaveAnExplicitRuntimeReadinessBoundary() {
        val profiles = ProfessionalSkillReadinessPolicy.applyAll()
        assertEquals(46, profiles.size)
        assertEquals(46, profiles.map { it.id }.distinct().size)
        assertEquals(
            23,
            profiles.count { it.readiness == SkillReadiness.INTEGRATED_NOT_DEVICE_VERIFIED }
        )
        assertEquals(
            23,
            profiles.count { it.readiness == SkillReadiness.MODEL_ASSISTED_TEXT_ONLY }
        )
        assertEquals(
            0,
            profiles.count { it.readiness == SkillReadiness.VERIFIED_ON_TARGET_DEVICE }
        )
        assertTrue(profiles.all {
            it.requiredEngines.isNotEmpty() &&
                it.expectedOutputs.isNotEmpty() &&
                it.qualityGates.isNotEmpty()
        })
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
