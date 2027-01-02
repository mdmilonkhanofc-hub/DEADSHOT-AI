package com.deadshot.ai.core.scheduling

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.WorkInfo
import com.google.common.util.concurrent.ListenableFuture
import androidx.work.await
import androidx.work.workDataOf
import com.deadshot.ai.DeadshotApplication
import com.deadshot.ai.core.brain.DataSensitivity
import com.deadshot.ai.core.network.ConnectivityMonitor
import com.deadshot.ai.core.network.ConnectivityState
import com.deadshot.ai.core.workflow.WorkflowStatus
import com.deadshot.ai.core.workflow.WorkflowExecutionResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.Executor
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.TimeUnit

/**
 * WorkManager-backed persistent task scheduler. Commands are kept only in the
 * encrypted Keystore-backed store; WorkManager input data contains an opaque ID.
 */
class OwnerTaskScheduler(
    context: Context,
    private val store: EncryptedOwnerScheduleStore
) {
    private val appContext = context.applicationContext
    private val workManager = WorkManager.getInstance(appContext)


    suspend fun schedule(
        command: String,
        runAtEpochMillis: Long,
        intervalMillis: Long? = null,
        requiresNetwork: Boolean = false
    ): OwnerScheduledTask {
        val normalized = command.trim()
        require(normalized.isNotBlank() && normalized.length <= MAX_COMMAND_CHARS) {
            "Scheduled command is empty or too long."
        }
        val now = System.currentTimeMillis()
        require(runAtEpochMillis > now + MINIMUM_LEAD_TIME_MILLIS) {
            "Choose a future time at least five seconds from now."
        }
        require(intervalMillis == null || intervalMillis >= OwnerScheduledTask.MIN_PERIODIC_INTERVAL_MILLIS) {
            "Android periodic work must repeat at least every 15 minutes."
        }

        val task = OwnerScheduledTask(
            id = UUID.randomUUID().toString(),
            command = normalized,
            runAtEpochMillis = runAtEpochMillis,
            intervalMillis = intervalMillis,
            requiresNetwork = requiresNetwork,
            enabled = true,
            status = OwnerScheduleOutcomePolicy.initialStatus(
                requiresNetwork = requiresNetwork,
                networkAvailable = hasNetwork()
            ),
            createdAtEpochMillis = now
        )
        store.put(task)
        try {
            enqueue(task)
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) { runCatching { store.remove(task.id) } }
            throw cancelled
        } catch (failure: Exception) {
            withContext(NonCancellable) { runCatching { store.remove(task.id) } }
            throw failure
        }
        return task
    }

    suspend fun cancel(id: String): Boolean {
        val current = store.find(id) ?: return false
        if (current.status !in setOf(
                OwnerScheduleStatus.SCHEDULED,
                OwnerScheduleStatus.RUNNING,
                OwnerScheduleStatus.AWAITING_APPROVAL
            )
        ) {
            return false
        }
        workManager.cancelUniqueWork(uniqueName(id)).await()
        var cancelled = false
        store.update(id) { latest ->
            if (latest.status in setOf(
                    OwnerScheduleStatus.SCHEDULED,
                    OwnerScheduleStatus.RUNNING,
                    OwnerScheduleStatus.AWAITING_APPROVAL
                )
            ) {
                cancelled = true
                latest.copy(
                    enabled = false,
                    status = OwnerScheduleStatus.CANCELLED,
                    lastResult = "Cancelled by owner. Any earlier external side effects must be checked before creating a replacement task."
                )
            } else latest
        }
        return cancelled
    }

    /**
     * Projects actual connectivity into the durable schedule journal. WorkManager
     * continues to own network gating; this status only makes the wait visible.
     */
    suspend fun syncNetworkStatus(networkAvailable: Boolean): Int {
        val candidates = store.list().filter {
            it.enabled && it.requiresNetwork &&
                it.status in setOf(OwnerScheduleStatus.SCHEDULED, OwnerScheduleStatus.WAITING_FOR_NETWORK)
        }
        var changed = 0
        candidates.forEach { candidate ->
            store.update(candidate.id) { current ->
                val desired = if (networkAvailable) {
                    OwnerScheduleStatus.SCHEDULED
                } else {
                    OwnerScheduleStatus.WAITING_FOR_NETWORK
                }
                if (current.status != desired &&
                    current.status in setOf(OwnerScheduleStatus.SCHEDULED, OwnerScheduleStatus.WAITING_FOR_NETWORK)
                ) {
                    changed += 1
                    current.copy(
                        status = desired,
                        lastResult = if (networkAvailable) {
                            "Network is available. WorkManager will execute when Android releases the constrained job."
                        } else {
                            "Waiting for validated internet. Android WorkManager retains the durable constrained task."
                        }
                    )
                } else current
            }
        }
        return changed
    }

    /**
     * Explicit owner resume for a task safely paused while offline. The command
     * is re-enqueued only after the owner taps Resume and runtime prerequisites exist.
     */
    suspend fun resumePaused(id: String): OwnerScheduledTask {
        val current = store.list().firstOrNull { it.id == id } ?: error("Scheduled task was not found.")
        val networkAvailable = hasNetwork()
        val brainReady = localBrainReady()
        require(OwnerScheduleOutcomePolicy.canOwnerResume(
            status = current.status,
            requiresNetwork = current.requiresNetwork,
            networkAvailable = networkAvailable,
            localBrainReady = brainReady
        )) {
            when {
                current.status !in setOf(
                    OwnerScheduleStatus.PAUSED_OFFLINE,
                    OwnerScheduleStatus.NEEDS_OWNER_RESUME
                ) -> "Only an offline-paused task can be resumed."
                current.requiresNetwork && !networkAvailable ->
                    "This task requires internet. It remains paused until a validated network is available."
                else ->
                    "No local Brain is loaded while offline. Load a local model or reconnect to the internet before resuming."
            }
        }
        val updated = store.update(id) { latest ->
            check(latest.status in setOf(
                OwnerScheduleStatus.PAUSED_OFFLINE,
                OwnerScheduleStatus.NEEDS_OWNER_RESUME
            )) { "Scheduled task is no longer paused." }
            latest.copy(
                enabled = true,
                status = OwnerScheduleStatus.SCHEDULED,
                runAtEpochMillis = System.currentTimeMillis() + MINIMUM_LEAD_TIME_MILLIS,
                lastResult = "Owner resumed the paused task. It was re-enqueued explicitly."
            )
        }
        try {
            enqueue(updated)
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                runCatching {
                    store.update(id) {
                        it.copy(
                            enabled = false,
                            status = OwnerScheduleStatus.NEEDS_OWNER_RESUME,
                            lastResult = "Owner requested resume, but Android could not enqueue the task. Tap Resume again after checking device/network state."
                        )
                    }
                }
            }
            throw cancelled
        } catch (failure: Exception) {
            store.update(id) {
                it.copy(
                    enabled = false,
                    status = OwnerScheduleStatus.NEEDS_OWNER_RESUME,
                    lastResult = "Resume enqueue failed: " +
                        (failure.message ?: failure.javaClass.simpleName).take(400)
                )
            }
            throw failure
        }
        return updated
    }

    private fun hasNetwork(): Boolean =
        ConnectivityMonitor(appContext).state.value != ConnectivityState.OFFLINE_LOCAL

    private fun localBrainReady(): Boolean =
        (appContext as? DeadshotApplication)?.container?.masterBrain?.health()?.localModelReady == true

    suspend fun list(): List<OwnerScheduledTask> = store.list()

    suspend fun get(id: String): OwnerScheduledTask? = store.find(id)

    /** Move a worker-owned record to the explicit owner-approval state. */
    suspend fun markAwaitingApproval(id: String, message: String): Boolean {
        val current = store.find(id) ?: return false
        var transitioned = false
        store.update(id) { task ->
            if (task.status !in setOf(
                    OwnerScheduleStatus.RUNNING,
                    OwnerScheduleStatus.APPROVAL_EXECUTING,
                    OwnerScheduleStatus.AWAITING_APPROVAL
                )
            ) {
                task
            } else {
                transitioned = true
                task.copy(
                    enabled = false,
                    status = OwnerScheduleStatus.AWAITING_APPROVAL,
                    lastResult = message.take(MAX_RESULT_CHARS)
                )
            }
        }
        return transitioned
    }

    /**
     * Atomically claims an owner approval so a stale worker, second tap or
     * concurrent cancellation cannot also start the same scheduled action.
     */
    suspend fun claimApprovalExecution(id: String): OwnerScheduledTask? {
        return try {
            store.update(id) { task ->
                check(task.status == OwnerScheduleStatus.AWAITING_APPROVAL) {
                    "Scheduled task is not waiting for owner approval."
                }
                task.copy(
                    enabled = false,
                    status = OwnerScheduleStatus.APPROVAL_EXECUTING,
                    lastResult = "Owner approval claimed; exact workflow step is executing."
                )
            }
        } catch (failure: IllegalStateException) {
            null
        }
    }

    /**
     * Commits the final result after an owner resumes a scheduled workflow.
     * A verified periodic run gets a fresh WorkManager request; all ambiguous,
     * rejected or unverified outcomes remain disabled and require review.
     */
    suspend fun recordApprovalOutcome(
        id: String,
        execution: WorkflowExecutionResult?,
        approvalCheckpointPersisted: Boolean = false
    ): OwnerScheduledTask {
        val outcome = OwnerScheduleOutcomePolicy.resolve(execution, approvalCheckpointPersisted)
        val now = System.currentTimeMillis()
        val summary = execution?.summary()?.take(MAX_RESULT_CHARS)
            ?: "Owner-approved workflow returned no execution receipt."
        val shouldRepeat = outcome == OwnerScheduleStatus.COMPLETED &&
            store.find(id)?.intervalMillis != null
        val updated = store.update(id) { task ->
            check(task.status == OwnerScheduleStatus.APPROVAL_EXECUTING) {
                "Scheduled owner approval is no longer the active execution."
            }
            task.copy(
                enabled = shouldRepeat,
                status = if (shouldRepeat) OwnerScheduleStatus.SCHEDULED else outcome,
                runAtEpochMillis = if (shouldRepeat) {
                    now + requireNotNull(task.intervalMillis)
                } else {
                    task.runAtEpochMillis
                },
                lastRunAtEpochMillis = now,
                lastResult = summary
            )
        }
        if (shouldRepeat) {
            try {
                enqueue(updated)
            } catch (cancelled: CancellationException) {
                withContext(NonCancellable) {
                    runCatching {
                        store.update(id) {
                            it.copy(
                                enabled = false,
                                status = OwnerScheduleStatus.NEEDS_REVIEW,
                                lastResult = "Verified run completed, but the next periodic schedule could not be enqueued. Review before retrying."
                            )
                        }
                    }
                }
                throw cancelled
            } catch (failure: Exception) {
                store.update(id) {
                    it.copy(
                        enabled = false,
                        status = OwnerScheduleStatus.NEEDS_REVIEW,
                        lastResult = "Verified run completed, but the next periodic schedule could not be enqueued: " +
                            (failure.message ?: failure.javaClass.simpleName)
                    )
                }
                throw failure
            }
        }
        return updated
    }

    /**
     * Reconciles approval claims left in progress after process death. This also
     * covers a crash after the external action completed but before the schedule
     * receipt was committed; ambiguous outcomes are never automatically replayed.
     */
    /**
     * Reconcile RUNNING journal rows against WorkManager's actual state. A worker
     * that is still running is left alone; missing or merely enqueued work is
     * disabled and requires owner review, because its external result may be unknown.
     */
    suspend fun reconcileInterruptedRunningExecutions(): Int {
        val candidates = store.list().filter { it.status == OwnerScheduleStatus.RUNNING }
        var reconciled = 0
        candidates.forEach { task ->
            val workInfos = workManager.getWorkInfosForUniqueWork(uniqueName(task.id)).awaitCancellable()
            val active = workInfos.any { it.state == WorkInfo.State.RUNNING }
            if (OwnerScheduleOutcomePolicy.shouldReconcileInterruptedRun(task.status, active)) {
                workManager.cancelUniqueWork(uniqueName(task.id)).await()
                store.update(task.id) { current ->
                    if (current.status == OwnerScheduleStatus.RUNNING) {
                        reconciled += 1
                        current.copy(
                            enabled = false,
                            status = OwnerScheduleStatus.NEEDS_REVIEW,
                            lastRunAtEpochMillis = System.currentTimeMillis(),
                            lastResult = "The scheduled worker is no longer running and its external result was not durably committed. Check remote side effects; automatic replay is disabled."
                        )
                    } else current
                }
            }
        }
        return reconciled
    }

    suspend fun reconcileInterruptedApprovalExecutions(): Int {
        val interrupted = store.list().filter {
            it.status == OwnerScheduleStatus.APPROVAL_EXECUTING
        }
        var reconciled = 0
        interrupted.forEach { task ->
            workManager.cancelUniqueWork(uniqueName(task.id)).await()
            store.update(task.id) { current ->
                if (current.status == OwnerScheduleStatus.APPROVAL_EXECUTING) {
                    reconciled += 1
                    current.copy(
                        enabled = false,
                        status = OwnerScheduleStatus.NEEDS_REVIEW,
                        lastRunAtEpochMillis = System.currentTimeMillis(),
                        lastResult = "Process stopped before the owner-approved workflow outcome was durably committed. Check remote side effects; automatic replay is disabled."
                    )
                } else current
            }
        }
        return reconciled
    }

    /**
     * Repairs the narrow crash window where the encrypted schedule journal was
     * committed but the process stopped before WorkManager accepted the request.
     *
     * Only SCHEDULED/WAITING_FOR_NETWORK rows with no WorkManager record are
     * restored. RUNNING, approval and uncertain terminal states are deliberately
     * excluded and are handled by the review/reconciliation paths below.
     */
    suspend fun reconcileMissingScheduledWork(): Int {
        val candidates = store.list().filter {
            it.enabled && it.status in setOf(
                OwnerScheduleStatus.SCHEDULED,
                OwnerScheduleStatus.WAITING_FOR_NETWORK
            )
        }
        var restored = 0
        candidates.forEach { candidate ->
            val existing = workManager
                .getWorkInfosForUniqueWork(uniqueName(candidate.id))
                .awaitCancellable()
            if (OwnerScheduleWorkPolicy.hasActiveWork(existing.map { it.state })) {
                return@forEach
            }

            val current = store.find(candidate.id) ?: return@forEach
            if (!current.enabled || current.status !in setOf(
                    OwnerScheduleStatus.SCHEDULED,
                    OwnerScheduleStatus.WAITING_FOR_NETWORK
                )
            ) return@forEach

            // KEEP does not replace a concurrently enqueued or running worker.
            // Completed historical WorkInfo rows do not block recovery of a still-
            // pending journal record after a crash between journal commit and enqueue.
            enqueue(current, keepExisting = true)
            restored += 1
        }
        return restored
    }

    /** Record a rejected or interrupted scheduled workflow without replaying it. */
    suspend fun markApprovalNeedsReview(id: String, message: String): Boolean {
        if (store.find(id) == null) return false
        // A stale or periodic WorkManager request must not wake up and replay
        // a task after the owner has rejected/reconciled its approval.
        workManager.cancelUniqueWork(uniqueName(id)).await()
        store.update(id) {
            it.copy(
                enabled = false,
                status = OwnerScheduleStatus.NEEDS_REVIEW,
                lastRunAtEpochMillis = System.currentTimeMillis(),
                lastResult = message.take(MAX_RESULT_CHARS)
            )
        }
        return true
    }

    suspend fun delete(id: String): Boolean {
        val current = store.find(id) ?: return false
        workManager.cancelUniqueWork(uniqueName(id)).await()
        store.remove(id)
        return current.enabled
    }

    private suspend fun enqueue(task: OwnerScheduledTask, keepExisting: Boolean = false) {
        val delay = (task.runAtEpochMillis - System.currentTimeMillis()).coerceAtLeast(0L)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(
                if (task.requiresNetwork) NetworkType.CONNECTED else NetworkType.NOT_REQUIRED
            )
            .build()
        val input = workDataOf(KEY_SCHEDULE_ID to task.id)
        val name = uniqueName(task.id)
        if (task.intervalMillis == null) {
            val request = OneTimeWorkRequestBuilder<OwnerScheduledTaskWorker>()
                .setInputData(input)
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .setConstraints(constraints)
                .addTag(TAG_OWNER_SCHEDULE)
                .build()
            workManager.enqueueUniqueWork(
                name,
                if (keepExisting) ExistingWorkPolicy.KEEP else ExistingWorkPolicy.REPLACE,
                request
            ).await()
        } else {
            val request = PeriodicWorkRequestBuilder<OwnerScheduledTaskWorker>(
                task.intervalMillis,
                TimeUnit.MILLISECONDS
            )
                .setInputData(input)
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .setConstraints(constraints)
                .addTag(TAG_OWNER_SCHEDULE)
                .build()
            workManager.enqueueUniquePeriodicWork(
                name,
                if (keepExisting) ExistingPeriodicWorkPolicy.KEEP else ExistingPeriodicWorkPolicy.REPLACE,
                request
            ).await()
        }
    }

    private fun uniqueName(id: String) = "deadshot-owner-schedule-$id"

    companion object {
        const val MAX_COMMAND_CHARS = 12_000
        const val MAX_RESULT_CHARS = 8_000
        const val MINIMUM_LEAD_TIME_MILLIS = 5_000L
        const val TAG_OWNER_SCHEDULE = "deadshot-owner-scheduled-task"
        const val KEY_SCHEDULE_ID = "owner_schedule_id"
    }
}


/** Await WorkManager's ListenableFuture without blocking the Android main thread. */
private suspend fun <T> ListenableFuture<T>.awaitCancellable(): T =
    suspendCancellableCoroutine { continuation ->
        addListener(
            {
                try {
                    continuation.resumeWith(Result.success(get()))
                } catch (failure: Throwable) {
                    continuation.resumeWith(Result.failure(failure.cause ?: failure))
                }
            },
            Executor { command -> command.run() }
        )
        continuation.invokeOnCancellation { cancel(true) }
    }

/** Executes the owner's original command through the same live workflow engine as Chat. */
class OwnerScheduledTaskWorker(
    context: Context,
    parameters: WorkerParameters
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val scheduleId = inputData.getString(OwnerTaskScheduler.KEY_SCHEDULE_ID)
            ?: return Result.failure()
        val application = applicationContext as? DeadshotApplication ?: return Result.failure()
        val container = try {
            application.container
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return Result.failure()
        }
        val store = container.ownerScheduledTaskStore
        val record = try {
            store.find(scheduleId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return Result.failure()
        } ?: return Result.failure()
        if (!record.enabled) return Result.success()

        val networkAvailable =
            container.connectivityMonitor.state.value != ConnectivityState.OFFLINE_LOCAL
        val localBrainReady = container.masterBrain.health().localModelReady
        if (record.requiresNetwork && !networkAvailable) {
            store.update(scheduleId) { current ->
                if (current.status == OwnerScheduleStatus.SCHEDULED ||
                    current.status == OwnerScheduleStatus.WAITING_FOR_NETWORK
                ) {
                    current.copy(
                        status = OwnerScheduleStatus.WAITING_FOR_NETWORK,
                        lastResult = "Waiting for validated internet. WorkManager will retry only after the network constraint is met."
                    )
                } else current
            }
            return Result.retry()
        }
        if (OwnerScheduleOutcomePolicy.shouldPauseForOffline(
                requiresNetwork = record.requiresNetwork,
                networkAvailable = networkAvailable,
                localBrainReady = localBrainReady
            )
        ) {
            store.update(scheduleId) { current ->
                if (current.status in setOf(
                        OwnerScheduleStatus.SCHEDULED,
                        OwnerScheduleStatus.WAITING_FOR_NETWORK
                    )
                ) {
                    current.copy(
                        enabled = false,
                        status = OwnerScheduleStatus.PAUSED_OFFLINE,
                        lastRunAtEpochMillis = System.currentTimeMillis(),
                        lastResult = "Paused safely: internet is unavailable and no local Brain model is loaded. No command was executed. Load a local model or reconnect, then tap Resume."
                    )
                } else current
            }
            return Result.success(
                Data.Builder()
                    .putString("owner_schedule_id", scheduleId)
                    .putString("owner_schedule_status", OwnerScheduleStatus.PAUSED_OFFLINE.name)
                    .build()
            )
        }

        var executionClaimed = false
        var priorRunInterrupted = false
        try {
            store.update(scheduleId) { current ->
                when {
                    !current.enabled -> current
                    current.status == OwnerScheduleStatus.SCHEDULED ||
                        current.status == OwnerScheduleStatus.WAITING_FOR_NETWORK -> {
                        executionClaimed = true
                        current.copy(status = OwnerScheduleStatus.RUNNING, lastResult = null)
                    }
                    current.status == OwnerScheduleStatus.RUNNING -> {
                        priorRunInterrupted = true
                        current.copy(
                            status = OwnerScheduleStatus.NEEDS_REVIEW,
                            enabled = false,
                            lastResult = "A previous scheduled execution was interrupted before its result was committed. It was not replayed."
                        )
                    }
                    else -> current
                }
            }
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                runCatching {
                    store.update(scheduleId) { current ->
                        if (current.status in setOf(
                                OwnerScheduleStatus.SCHEDULED,
                                OwnerScheduleStatus.RUNNING
                            )
                        ) {
                            current.copy(
                                status = OwnerScheduleStatus.CANCELLED,
                                enabled = false,
                                lastResult = "Cancelled before command execution began."
                            )
                        } else current
                    }
                }
            }
            throw cancelled
        } catch (_: Exception) {
            return Result.failure()
        }
        if (!executionClaimed) {
            return if (priorRunInterrupted) Result.failure() else Result.success()
        }

        val execution = try {
            container.commandDrivenWorkflowExecutor.handle(
                ownerCommand = record.command,
                sensitivity = DataSensitivity.PERSONAL,
                originatingScheduleId = record.id
            )
        } catch (cancelled: CancellationException) {
            // Scheduled commands may contain external side effects. Never silently
            // retry a cancelled run; persist a terminal state requiring reconciliation.
            withContext(NonCancellable) {
                runCatching {
                    store.update(scheduleId) { current ->
                        if (current.status == OwnerScheduleStatus.RUNNING) {
                            current.copy(
                                status = OwnerScheduleStatus.CANCELLED,
                                enabled = false,
                                lastRunAtEpochMillis = System.currentTimeMillis(),
                                lastResult = "Cancelled by owner or WorkManager. Check external side effects before scheduling again."
                            )
                        } else current
                    }
                }
            }
            throw cancelled
        } catch (failure: Exception) {
            val message = failure.message ?: failure.javaClass.simpleName
            withContext(NonCancellable) {
                runCatching {
                    store.update(scheduleId) { current ->
                        if (current.status == OwnerScheduleStatus.RUNNING) {
                            current.copy(
                                status = OwnerScheduleStatus.FAILED,
                                enabled = false,
                                lastRunAtEpochMillis = System.currentTimeMillis(),
                                lastResult = "Execution failed; no automatic retry was made: $message"
                            )
                        } else current
                    }
                }
            }
            // No automatic retries: the command may have reached an external system
            // before a transport failure was observed.
            return Result.failure()
        }

        val result = execution.execution
        // A generated draft or an execution without an independent receipt must
        // never be persisted as COMPLETED or trigger another periodic side effect.
        val approvalCheckpointPersisted =
            container.commandDrivenWorkflowExecutor.pendingApproval.value?.scheduleId == record.id
        val status = OwnerScheduleOutcomePolicy.resolve(result, approvalCheckpointPersisted)
        val message = execution.text.take(MAX_RESULT_CHARS)
        val completedAt = System.currentTimeMillis()
        val continuePeriodic = OwnerScheduleOutcomePolicy.shouldContinuePeriodic(record, status)
        try {
            store.update(scheduleId) { current ->
                // The Chat approval/recovery path may already have claimed or
                // reconciled this run. A stale worker result must not overwrite it.
                if (current.status != OwnerScheduleStatus.RUNNING) {
                    current
                } else current.copy(
                    status = if (continuePeriodic) OwnerScheduleStatus.SCHEDULED else status,
                    enabled = continuePeriodic,
                    runAtEpochMillis = if (continuePeriodic) {
                        completedAt + requireNotNull(current.intervalMillis)
                    } else current.runAtEpochMillis,
                    lastRunAtEpochMillis = completedAt,
                    lastResult = message
                )
            }
        } catch (cancelled: CancellationException) {
            // Execution may already have completed. Mark it for review, not retry.
            withContext(NonCancellable) {
                runCatching {
                    store.update(scheduleId) { current ->
                        if (current.status == OwnerScheduleStatus.RUNNING) {
                            current.copy(
                                status = OwnerScheduleStatus.NEEDS_REVIEW,
                                enabled = false,
                                lastRunAtEpochMillis = completedAt,
                                lastResult = "Execution result was produced but the schedule receipt commit was cancelled. Verify side effects before retrying."
                            )
                        } else current
                    }
                }
            }
            throw cancelled
        } catch (failure: Exception) {
            // A real workflow result exists but could not be durably committed.
            // Mark review instead of allowing WorkManager to retry the side effect.
            withContext(NonCancellable) {
                runCatching {
                    store.update(scheduleId) { current ->
                        if (current.status == OwnerScheduleStatus.RUNNING) {
                            current.copy(
                                status = OwnerScheduleStatus.NEEDS_REVIEW,
                                enabled = false,
                                lastRunAtEpochMillis = completedAt,
                                lastResult = "Execution result could not be durably committed: " +
                                    (failure.message ?: failure.javaClass.simpleName) +
                                    ". Verify external side effects before retrying."
                            )
                        } else current
                    }
                }
            }
            return Result.failure()
        }

        // A periodic schedule continues only after a successful, completed run.
        // Approval, review, failure or blocked outcomes terminate periodic work;
        // there is no automatic replay of potentially external side effects.
        val workResult = if (continuePeriodic || status == OwnerScheduleStatus.COMPLETED) {
            Result.success(
                Data.Builder()
                    .putString("owner_schedule_id", scheduleId)
                    .putString("owner_schedule_status", status.name)
                    .build()
            )
        } else {
            Result.failure(
                Data.Builder()
                    .putString("owner_schedule_id", scheduleId)
                    .putString("owner_schedule_status", status.name)
                    .putString("owner_schedule_result", message.take(1_000))
                    .build()
            )
        }
        return workResult
    }

    private companion object {
        const val MAX_RESULT_CHARS = 8_000
    }
}
