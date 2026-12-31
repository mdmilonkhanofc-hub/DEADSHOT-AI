package com.deadshot.ai.core.skills

import com.deadshot.ai.core.capability.CapabilityRegistry
import com.deadshot.ai.core.capability.OfflineBehavior
import com.deadshot.ai.core.capability.RiskLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Test

class SkillMotionCompilerTest {
    private fun manifest(id: String = "notes.create") = SkillMotionManifest(
        capabilityId = id, capabilityVersion = "1.0.0", profileClass = MotionProfileClass.FILE,
        states = SkillMotionState.entries.toSet(), events = SkillMotionEvent.entries.toSet(),
        progressSource = "executor.step-events;verification.receipt",
        accessibilityLabels = SkillMotionState.entries.associateWith { "কাজের অবস্থা: " + it.name },
        reducedMotionFallback = MotionIntensity.REDUCED, lowResourceProfile = MotionIntensity.REDUCED,
        testVectors = listOf(
            SkillMotionTestVector(
                listOf(SkillMotionEvent.START, SkillMotionEvent.STEP_STARTED,
                    SkillMotionEvent.VERIFICATION_STARTED, SkillMotionEvent.VERIFIED),
                SkillMotionState.SUCCESS
            ),
            SkillMotionTestVector(listOf(SkillMotionEvent.VERIFIED), SkillMotionState.IDLE)
        )
    )

    @Test fun compilesVersionBoundProfileAndTransitions() {
        val profile = SkillMotionCompiler().compile(manifest())
        assertEquals("notes.create@1.0.0", profile.id)
        assertEquals(SkillMotionState.SUCCESS, profile.transitions[SkillMotionEvent.VERIFIED])
    }

    @Test fun rejectsStaticFallbackBecauseEverySkillMustRemainAnimated() {
        val invalid = manifest().copy(
            reducedMotionFallback = MotionIntensity.STATIC
        )
        assertThrows(IllegalArgumentException::class.java) {
            SkillMotionCompiler().compile(invalid)
        }
    }

    @Test fun reducedMotionRetainsVisibleMotion() {
        val profile = SkillMotionCompiler().compile(manifest())
        assertEquals(MotionIntensity.REDUCED, profile.reducedMotionFallback)
        assertEquals(MotionIntensity.REDUCED, profile.lowResourceProfile)
    }

    @Test fun rejectsMissingRequiredState() {
        val invalid = manifest().copy(states = setOf(SkillMotionState.IDLE))
        assertThrows(IllegalArgumentException::class.java) { SkillMotionCompiler().compile(invalid) }
    }

    @Test fun registrationBindsMotionAndCapability() {
        val registry = CapabilityRegistry(emptyList())
        val catalog = MotionProfileCatalog()
        val service = SkillRegistrationService(SkillMotionCompiler(), catalog, registry)
        val profile = service.register(manifest(), "Create local note", OfflineBehavior.FULL_LOCAL, RiskLevel.LOW, false)
        assertNotNull(catalog.get(profile.id))
        assertEquals(profile.id, registry.find("notes.create")?.motionProfileId)
        assertThrows(IllegalArgumentException::class.java) {
            service.register(manifest(), "Duplicate", OfflineBehavior.FULL_LOCAL, RiskLevel.LOW, false)
        }
    }
}
