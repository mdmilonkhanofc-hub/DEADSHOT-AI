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
import androidx.work.await
import androidx.work.workDataOf
import com.deadshot.ai.DeadshotApplication
import com.deadshot.ai.core.brain.DataSensitivity
import com.deadshot.ai.core.workflow.WorkflowStatus
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * WorkManager-backed persistent task scheduler. Commands are kept only in the
 * encrypted Keystore-backed store; WorkManager input data contains an opaque ID.
 */
class OwnerTaskScheduler(
    context: Context,
    private val store: EncryptedOwnerScheduleStore
) {
    private val workManager = WorkManager.getInstance(context.applicationContext)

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
            status = OwnerScheduleStatus.SCHEDULED,
            createdAtEpochMillis = now
        )
        store.put(task)
        try {
            enqueue(task)
        } catch (failure: Exception) {
            runCatching { store.remove(task.id) }
            throw failure
        }
        return task
    }

    suspend fun cancel(id: String): Boolean {
        val current = store.find(id) ?: return false
        workManager.cancelUniqueWork(uniqueName(id)).await()
        store.update(id) {
            it.copy(enabled = false, status = OwnerScheduleStatus.CANCELLED)
        }
        return current.enabled
    }

    suspend fun list(): List<OwnerScheduledTask> = store.list()

    suspend fun get(id: String): OwnerScheduledTask? = store.find(id)

    suspend fun delete(id: String): Boolean {
        val current = store.find(id) ?: return false
        workManager.cancelUniqueWork(uniqueName(id)).await()
        store.remove(id)
        return current.enabled
    }

    private suspend fun enqueue(task: OwnerScheduledTask) {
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
            workManager.enqueueUniqueWork(name, ExistingWorkPolicy.REPLACE, request).await()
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
            workManager.enqueueUniquePeriodicWork(name, ExistingPeriodicWorkPolicy.REPLACE, request).await()
        }
    }

    private fun uniqueName(id: String) = "deadshot-owner-schedule-$id"

    companion object {
        const val MAX_COMMAND_CHARS = 12_000
        const val MINIMUM_LEAD_TIME_MILLIS = 5_000L
        const val TAG_OWNER_SCHEDULE = "deadshot-owner-scheduled-task"
        const val KEY_SCHEDULE_ID = "owner_schedule_id"
    }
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
        val container = runCatching { application.container }.getOrNull() ?: return Result.failure()
        val store = container.ownerScheduledTaskStore
        val record = runCatching { store.find(scheduleId) }.getOrNull() ?: return Result.failure()
        if (!record.enabled) return Result.success()

        runCatching {
            store.update(scheduleId) {
                it.copy(status = OwnerScheduleStatus.RUNNING, lastResult = null)
            }
        }.getOrElse { return Result.failure() }

        val execution = try {
            container.commandDrivenWorkflowExecutor.handle(
                ownerCommand = record.command,
                sensitivity = DataSensitivity.PERSONAL
            )
        } catch (failure: kotlinx.coroutines.CancellationException) {
            throw failure
        } catch (failure: Exception) {
            val message = failure.message ?: failure.javaClass.simpleName
            runCatching {
                store.update(scheduleId) {
                    it.copy(
                        status = OwnerScheduleStatus.FAILED,
                        lastRunAtEpochMillis = System.currentTimeMillis(),
                        lastResult = "Execution failed; no automatic retry was made: $message"
                    )
                }
            }
            // No automatic retries: the command may have reached an external system
            // before a transport failure was observed.
            return Result.failure()
        }

        val result = execution.execution
        val status = when {
            result == null -> OwnerScheduleStatus.NEEDS_REVIEW
            result.status == WorkflowStatus.PAUSED_FOR_APPROVAL -> OwnerScheduleStatus.AWAITING_APPROVAL
            result.status == WorkflowStatus.FAILED || result.status == WorkflowStatus.BLOCKED ->
                OwnerScheduleStatus.FAILED
            else -> OwnerScheduleStatus.COMPLETED
        }
        val message = execution.text.take(MAX_RESULT_CHARS)
        val completedAt = System.currentTimeMillis()
        val continuePeriodic = record.intervalMillis != null &&
            record.enabled &&
            status == OwnerScheduleStatus.COMPLETED
        runCatching {
            store.update(scheduleId) {
                it.copy(
                    status = if (continuePeriodic) OwnerScheduleStatus.SCHEDULED else status,
                    enabled = continuePeriodic,
                    runAtEpochMillis = if (continuePeriodic) {
                        completedAt + requireNotNull(it.intervalMillis)
                    } else it.runAtEpochMillis,
                    lastRunAtEpochMillis = completedAt,
                    lastResult = message
                )
            }
        }.getOrElse { return Result.failure() }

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
