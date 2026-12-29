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

    @Test fun aStepCannotResumeFromApprovalWithoutTheMissionApprovalTransition() {
        val awaiting = step(MissionStepState.AWAITING_APPROVAL)

        assertFalse(
            MissionStepTransitionPolicy.allows(
                MissionState.RUNNING, awaiting, MissionStepState.RUNNING, pendingApprovalStepId = null
            )
        )
        assertFalse(
            MissionStepTransitionPolicy.allows(
                MissionState.RUNNING, awaiting, MissionStepState.RUNNING, pendingApprovalStepId = "step-1"
            )
        )
    }

    @Test fun aStepCanEnterApprovalOnlyForTheExactMissionPendingRequest() {
        val running = step(MissionStepState.RUNNING)

        assertTrue(
            MissionStepTransitionPolicy.allows(
                MissionState.AWAITING_APPROVAL, running, MissionStepState.AWAITING_APPROVAL, "step-1"
            )
        )
        assertFalse(
            MissionStepTransitionPolicy.allows(
                MissionState.AWAITING_APPROVAL, running, MissionStepState.AWAITING_APPROVAL, "another-step"
            )
        )
        assertFalse(
            MissionStepTransitionPolicy.allows(
                MissionState.RUNNING, running, MissionStepState.AWAITING_APPROVAL, null
            )
        )
    }

    @Test fun pendingStepCanEnterRunningOnlyWhenMissionIsExecuting() {
        val pending = step(MissionStepState.PENDING, dependencies = listOf("dependency"))
        assertTrue(
            MissionStepTransitionPolicy.allows(
                MissionState.RUNNING, pending, MissionStepState.RUNNING, null
            )
        )
    }

    @Test fun pausingCannotBypassAnExistingOwnerApproval() {
        assertTrue(MissionApprovalTransitionPolicy.requiresVerifiedGrant(
            MissionState.AWAITING_APPROVAL, MissionState.RUNNING, hasPendingApproval = true
        ))
        assertTrue(MissionApprovalTransitionPolicy.requiresVerifiedGrant(
            MissionState.PAUSED, MissionState.RUNNING, hasPendingApproval = true
        ))
        assertFalse(MissionApprovalTransitionPolicy.requiresVerifiedGrant(
            MissionState.PAUSED, MissionState.RUNNING, hasPendingApproval = false
        ))
        assertFalse(MissionApprovalTransitionPolicy.requiresVerifiedGrant(
            MissionState.RUNNING, MissionState.VERIFYING, hasPendingApproval = false
        ))
    }

    @Test fun missionCannotCompleteUntilEveryStepHasVerifiedEvidence() {
        assertFalse(MissionCompletionPolicy.canComplete(emptyList()))
        assertFalse(MissionCompletionPolicy.canComplete(listOf(step(MissionStepState.RUNNING))))
        assertFalse(
            MissionCompletionPolicy.canComplete(
                listOf(step(MissionStepState.VERIFIED).copy(evidenceReference = null))
            )
        )
        assertTrue(
            MissionCompletionPolicy.canComplete(
                listOf(step(MissionStepState.VERIFIED).copy(evidenceReference = "readback:sha256:verified"))
            )
        )
        assertFalse(
            MissionCompletionPolicy.canComplete(
                listOf(
                    step(MissionStepState.VERIFIED).copy(evidenceReference = "verified:one"),
                    step(MissionStepState.PENDING).copy(id = "step-2")
                )
            )
        )
    }

    private fun step(
        state: MissionStepState,
        dependencies: List<String> = emptyList()
    ) = MissionStepSnapshot(
        id = "step-1",
        capabilityId = "notes.create",
        dependencies = dependencies,
        sideEffect = MissionSideEffect.NONE,
        idempotencyKey = null,
        payloadHash = null,
        resourceLocks = emptySet(),
        state = state,
        updatedAt = System.currentTimeMillis()
    )

    private fun plan(steps: List<MissionStepSpec>) = MissionPlan(
        missionId = "mission-0001",
        goal = "Test mission",
        planVersion = "1.0.0",
        steps = steps,
        expiresAt = System.currentTimeMillis() + 60_000L
    )
}
