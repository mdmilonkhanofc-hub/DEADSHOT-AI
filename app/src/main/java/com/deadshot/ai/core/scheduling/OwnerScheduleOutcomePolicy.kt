package com.deadshot.ai.core.scheduling

import com.deadshot.ai.core.workflow.WorkflowExecutionResult
import com.deadshot.ai.core.workflow.WorkflowStatus

/**
 * Maps a workflow result to the durable scheduled-task state.
 *
 * A scheduled command is COMPLETED only when the workflow itself completed
 * and every step carries an independent verification receipt. Draft-only,
 * partially verified, approval-pending and ambiguous outcomes stop periodic
 * execution and require owner review.
 */
object OwnerScheduleOutcomePolicy {
    fun resolve(
        execution: WorkflowExecutionResult?,
        approvalCheckpointPersisted: Boolean = false
    ): OwnerScheduleStatus {
        if (execution == null) return OwnerScheduleStatus.NEEDS_REVIEW
        return when (execution.status) {
            WorkflowStatus.PAUSED_FOR_APPROVAL ->
                if (approvalCheckpointPersisted) OwnerScheduleStatus.AWAITING_APPROVAL
                else OwnerScheduleStatus.NEEDS_REVIEW
            WorkflowStatus.FAILED,
            WorkflowStatus.BLOCKED -> OwnerScheduleStatus.FAILED
            WorkflowStatus.COMPLETED ->
                if (execution.independentlyVerified) {
                    OwnerScheduleStatus.COMPLETED
                } else {
                    OwnerScheduleStatus.NEEDS_REVIEW
                }
            WorkflowStatus.COMPLETED_WITH_UNVERIFIED_STEPS,
            WorkflowStatus.COMPLETED_WITH_TEXT_ONLY_STEPS -> OwnerScheduleStatus.NEEDS_REVIEW
        }
    }

    /**
     * A RUNNING journal row is not evidence that a worker is still alive. During
     * startup recovery we preserve only a WorkManager job that is actually RUNNING;
     * ENQUEUED/FAILED/absent jobs may have lost an uncommitted external result.
     */
    fun shouldReconcileInterruptedRun(
        status: OwnerScheduleStatus,
        hasActiveWorkManagerWorker: Boolean
    ): Boolean =
        status == OwnerScheduleStatus.RUNNING && !hasActiveWorkManagerWorker

    fun initialStatus(requiresNetwork: Boolean, networkAvailable: Boolean): OwnerScheduleStatus =
        if (requiresNetwork && !networkAvailable) {
            OwnerScheduleStatus.WAITING_FOR_NETWORK
        } else {
            OwnerScheduleStatus.SCHEDULED
        }

    fun shouldPauseForOffline(
        requiresNetwork: Boolean,
        networkAvailable: Boolean,
        localBrainReady: Boolean
    ): Boolean = !requiresNetwork && !networkAvailable && !localBrainReady

    fun canOwnerResume(
        status: OwnerScheduleStatus,
        requiresNetwork: Boolean,
        networkAvailable: Boolean,
        localBrainReady: Boolean
    ): Boolean =
        status in setOf(OwnerScheduleStatus.PAUSED_OFFLINE, OwnerScheduleStatus.NEEDS_OWNER_RESUME) &&
            (!requiresNetwork || networkAvailable) &&
            (networkAvailable || localBrainReady)

    fun shouldContinuePeriodic(
        task: OwnerScheduledTask,
        outcome: OwnerScheduleStatus
    ): Boolean =
        task.enabled &&
            task.intervalMillis != null &&
            outcome == OwnerScheduleStatus.COMPLETED
}
