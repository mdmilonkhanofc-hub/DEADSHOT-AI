package com.deadshot.ai.core.mission

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class MissionPlanValidatorTest {
    @Test fun returnsDependencyOrderedPlan() {
        val plan = plan(listOf(
            MissionStepSpec("second", "notes.create", listOf("first")),
            MissionStepSpec("first", "notes.create")
        ))
        assertEquals(listOf("first", "second"), MissionPlanValidator.topologicalOrder(plan).map { it.id })
    }

    @Test fun rejectsDependencyCycle() {
        val plan = plan(listOf(
            MissionStepSpec("a", "notes.create", listOf("b")),
            MissionStepSpec("b", "notes.create", listOf("a"))
        ))
        assertThrows(IllegalArgumentException::class.java) { MissionPlanValidator.topologicalOrder(plan) }
    }

    @Test fun rejectsNonIdempotentExternalStepWithoutPayloadBinding() {
        val plan = plan(listOf(
            MissionStepSpec("publish", "youtube.publish", sideEffect = MissionSideEffect.EXTERNAL_NON_IDEMPOTENT)
        ))
        assertThrows(IllegalArgumentException::class.java) { MissionPlanValidator.topologicalOrder(plan) }
    }

    @Test fun ownerCancellationIsAllowedBeforeMissionCompletion() {
        assertTrue(MissionStateTransitions.allows(MissionState.RUNNING, MissionState.CANCELLED))
        assertTrue(MissionStateTransitions.allows(MissionState.VERIFYING, MissionState.CANCELLED))
        assertFalse(MissionStateTransitions.allows(MissionState.COMPLETED, MissionState.CANCELLED))
    }

    private fun plan(steps: List<MissionStepSpec>) = MissionPlan(
        missionId = "mission-0001",
        goal = "Test mission",
        planVersion = "1.0.0",
        steps = steps,
        expiresAt = System.currentTimeMillis() + 60_000L
    )
}
