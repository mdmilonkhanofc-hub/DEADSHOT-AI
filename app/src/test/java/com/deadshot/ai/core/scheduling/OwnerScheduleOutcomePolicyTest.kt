package com.deadshot.ai.core.scheduling

import com.deadshot.ai.core.brain.BrainTaskResult
import com.deadshot.ai.core.brain.DataSensitivity
import com.deadshot.ai.core.brain.SkillVerificationReceipt
import com.deadshot.ai.core.brain.TaskStatus
import com.deadshot.ai.core.workflow.WorkflowExecutionResult
import com.deadshot.ai.core.workflow.WorkflowStatus
import com.deadshot.ai.core.workflow.WorkflowStepResult
import com.deadshot.ai.core.workflow.WorkflowStepStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnerScheduleOutcomePolicyTest {
    @Test
    fun onlyIndependentlyVerifiedCompletionIsMarkedCompleted() {
        assertEquals(
            OwnerScheduleStatus.COMPLETED,
            OwnerScheduleOutcomePolicy.resolve(execution(WorkflowStatus.COMPLETED, verified = true))
        )
        assertEquals(
            OwnerScheduleStatus.NEEDS_REVIEW,
            OwnerScheduleOutcomePolicy.resolve(execution(WorkflowStatus.COMPLETED, verified = false))
        )
        assertEquals(
            OwnerScheduleStatus.NEEDS_REVIEW,
            OwnerScheduleOutcomePolicy.resolve(
                execution(WorkflowStatus.COMPLETED_WITH_UNVERIFIED_STEPS, verified = false)
            )
        )
        assertEquals(
            OwnerScheduleStatus.NEEDS_REVIEW,
            OwnerScheduleOutcomePolicy.resolve(
                execution(WorkflowStatus.COMPLETED_WITH_TEXT_ONLY_STEPS, verified = false)
            )
        )
    }

    @Test
    fun approvalFailureAndMissingResultsRemainNonSuccessful() {
        assertEquals(
            OwnerScheduleStatus.AWAITING_APPROVAL,
            OwnerScheduleOutcomePolicy.resolve(
                execution(WorkflowStatus.PAUSED_FOR_APPROVAL, verified = false),
                approvalCheckpointPersisted = true
            )
        )
        assertEquals(
            OwnerScheduleStatus.NEEDS_REVIEW,
            OwnerScheduleOutcomePolicy.resolve(
                execution(WorkflowStatus.PAUSED_FOR_APPROVAL, verified = false),
                approvalCheckpointPersisted = false
            )
        )
        assertEquals(
            OwnerScheduleStatus.FAILED,
            OwnerScheduleOutcomePolicy.resolve(execution(WorkflowStatus.FAILED, verified = false))
        )
        assertEquals(
            OwnerScheduleStatus.FAILED,
            OwnerScheduleOutcomePolicy.resolve(execution(WorkflowStatus.BLOCKED, verified = false))
        )
        assertEquals(OwnerScheduleStatus.NEEDS_REVIEW, OwnerScheduleOutcomePolicy.resolve(null))
    }

    @Test
    fun interruptedWorkerIsReviewedOnlyWhenWorkManagerHasNoLiveWorker() {
        assertTrue(
            OwnerScheduleOutcomePolicy.shouldReconcileInterruptedRun(
                OwnerScheduleStatus.RUNNING,
                hasActiveWorkManagerWorker = false
            )
        )
        assertFalse(
            OwnerScheduleOutcomePolicy.shouldReconcileInterruptedRun(
                OwnerScheduleStatus.RUNNING,
                hasActiveWorkManagerWorker = true
            )
        )
        assertFalse(
            OwnerScheduleOutcomePolicy.shouldReconcileInterruptedRun(
                OwnerScheduleStatus.SCHEDULED,
                hasActiveWorkManagerWorker = false
            )
        )
        assertFalse(
            OwnerScheduleOutcomePolicy.shouldReconcileInterruptedRun(
                OwnerScheduleStatus.NEEDS_REVIEW,
                hasActiveWorkManagerWorker = false
            )
        )
    }

    @Test
    fun networkRequiredTasksWaitAndResumeWhenConnectivityReturns() {
        assertEquals(
            OwnerScheduleStatus.WAITING_FOR_NETWORK,
            OwnerScheduleOutcomePolicy.initialStatus(
                requiresNetwork = true,
                networkAvailable = false
            )
        )
        assertEquals(
            OwnerScheduleStatus.SCHEDULED,
            OwnerScheduleOutcomePolicy.initialStatus(
                requiresNetwork = true,
                networkAvailable = true
            )
        )
        assertEquals(
            OwnerScheduleStatus.SCHEDULED,
            OwnerScheduleOutcomePolicy.initialStatus(
                requiresNetwork = false,
                networkAvailable = false
            )
        )
    }

    @Test
    fun localOnlyTaskPausesWhenOfflineWithoutLoadedLocalBrain() {
        assertTrue(
            OwnerScheduleOutcomePolicy.shouldPauseForOffline(
                requiresNetwork = false,
                networkAvailable = false,
                localBrainReady = false
            )
        )
        assertFalse(
            OwnerScheduleOutcomePolicy.shouldPauseForOffline(
                requiresNetwork = false,
                networkAvailable = false,
                localBrainReady = true
            )
        )
        assertFalse(
            OwnerScheduleOutcomePolicy.shouldPauseForOffline(
                requiresNetwork = true,
                networkAvailable = false,
                localBrainReady = false
            )
        )
        assertFalse(
            OwnerScheduleOutcomePolicy.shouldPauseForOffline(
                requiresNetwork = false,
                networkAvailable = true,
                localBrainReady = false
            )
        )
    }

    @Test
    fun offlinePausedTaskRequiresExplicitOwnerResumeAndAvailableRuntime() {
        assertTrue(
            OwnerScheduleOutcomePolicy.canOwnerResume(
                status = OwnerScheduleStatus.PAUSED_OFFLINE,
                requiresNetwork = false,
                networkAvailable = false,
                localBrainReady = true
            )
        )
        assertTrue(
            OwnerScheduleOutcomePolicy.canOwnerResume(
                status = OwnerScheduleStatus.NEEDS_OWNER_RESUME,
                requiresNetwork = true,
                networkAvailable = true,
                localBrainReady = false
            )
        )
        assertFalse(
            OwnerScheduleOutcomePolicy.canOwnerResume(
                status = OwnerScheduleStatus.PAUSED_OFFLINE,
                requiresNetwork = true,
                networkAvailable = false,
                localBrainReady = true
            )
        )
        assertFalse(
            OwnerScheduleOutcomePolicy.canOwnerResume(
                status = OwnerScheduleStatus.PAUSED_OFFLINE,
                requiresNetwork = false,
                networkAvailable = false,
                localBrainReady = false
            )
        )
        assertFalse(
            OwnerScheduleOutcomePolicy.canOwnerResume(
                status = OwnerScheduleStatus.RUNNING,
                requiresNetwork = false,
                networkAvailable = true,
                localBrainReady = true
            )
        )
    }

    @Test
    fun periodicWorkContinuesOnlyForEnabledVerifiedCompletion() {
        val now = System.currentTimeMillis()
        val periodic = OwnerScheduledTask(
            id = "schedule-0001",
            command = "Create and verify the daily report.",
            runAtEpochMillis = now + 60_000L,
            intervalMillis = OwnerScheduledTask.MIN_PERIODIC_INTERVAL_MILLIS,
            requiresNetwork = false,
            enabled = true,
            status = OwnerScheduleStatus.SCHEDULED,
            createdAtEpochMillis = now
        )

        assertTrue(
            OwnerScheduleOutcomePolicy.shouldContinuePeriodic(
                periodic,
                OwnerScheduleStatus.COMPLETED
            )
        )
        assertFalse(
            OwnerScheduleOutcomePolicy.shouldContinuePeriodic(
                periodic,
                OwnerScheduleStatus.NEEDS_REVIEW
            )
        )
        assertFalse(
            OwnerScheduleOutcomePolicy.shouldContinuePeriodic(
                periodic,
                OwnerScheduleStatus.AWAITING_APPROVAL
            )
        )
        assertFalse(
            OwnerScheduleOutcomePolicy.shouldContinuePeriodic(
                periodic.copy(enabled = false),
                OwnerScheduleStatus.COMPLETED
            )
        )
        assertFalse(
            OwnerScheduleOutcomePolicy.shouldContinuePeriodic(
                periodic.copy(intervalMillis = null),
                OwnerScheduleStatus.COMPLETED
            )
        )
    }

    private fun execution(
        status: WorkflowStatus,
        verified: Boolean
    ): WorkflowExecutionResult {
        val taskId = "workflow-0001.step-1"
        val skillId = "notes.create"
        val taskResult = if (verified) {
            BrainTaskResult(
                taskId = taskId,
                status = TaskStatus.SUCCEEDED,
                message = "Independent read-back verification passed.",
                output = "report-2026-12-29",
                verificationReceipt = SkillVerificationReceipt(
                    taskId = taskId,
                    skillId = skillId,
                    sensitivity = DataSensitivity.PUBLIC,
                    executionNonce = "test-execution-nonce",
                    verifierId = "test.read-back",
                    verifierVersion = "1.0.0",
                    artifactId = "artifact-0001",
                    artifactSha256 = "a".repeat(64),
                    evidenceReference = "room://notes/artifact-0001",
                    inputSha256 = "b".repeat(64),
                    outputSha256 = "c".repeat(64),
                    verifiedAtEpochMillis = System.currentTimeMillis()
                )
            )
        } else {
            BrainTaskResult(
                taskId = taskId,
                status = TaskStatus.SUCCEEDED_UNVERIFIED,
                message = "Adapter output has not been independently verified.",
                output = "draft-output",
                verificationReceipt = null
            )
        }
        val step = WorkflowStepResult(
            stepId = "step-1",
            skillId = skillId,
            status = if (verified) WorkflowStepStatus.SUCCEEDED
                else WorkflowStepStatus.EXECUTED_UNVERIFIED,
            message = taskResult.message,
            taskResult = taskResult
        )
        return WorkflowExecutionResult(
            workflowId = "workflow-0001",
            title = "Scheduled workflow outcome test",
            status = status,
            steps = listOf(step)
        )
    }
}
