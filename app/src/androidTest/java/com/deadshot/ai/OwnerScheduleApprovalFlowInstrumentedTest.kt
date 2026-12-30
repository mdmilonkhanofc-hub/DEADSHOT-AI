package com.deadshot.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.deadshot.ai.core.scheduling.EncryptedOwnerScheduleStore
import com.deadshot.ai.core.scheduling.OwnerScheduledTask
import com.deadshot.ai.core.scheduling.OwnerScheduleStatus
import com.deadshot.ai.core.scheduling.OwnerTaskScheduler
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class OwnerScheduleApprovalFlowInstrumentedTest {
    @Test
    fun cancelPendingApprovalClearsRunnableScheduleButCannotLieAboutExecutingAction() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = EncryptedOwnerScheduleStore(context)
        val scheduler = OwnerTaskScheduler(context, store)
        val now = System.currentTimeMillis()

        val pendingId = UUID.randomUUID().toString()
        store.put(
            OwnerScheduledTask(
                id = pendingId,
                command = "Wait for owner approval before publishing.",
                runAtEpochMillis = now + 60_000L,
                intervalMillis = null,
                requiresNetwork = true,
                enabled = false,
                status = OwnerScheduleStatus.AWAITING_APPROVAL,
                createdAtEpochMillis = now
            )
        )
        val executingId = UUID.randomUUID().toString()
        store.put(
            OwnerScheduledTask(
                id = executingId,
                command = "Execute the already-approved remote update.",
                runAtEpochMillis = now + 60_000L,
                intervalMillis = null,
                requiresNetwork = true,
                enabled = false,
                status = OwnerScheduleStatus.APPROVAL_EXECUTING,
                createdAtEpochMillis = now
            )
        )
        try {
            assertTrue(scheduler.cancel(pendingId))
            assertEquals(OwnerScheduleStatus.CANCELLED, store.find(pendingId)?.status)
            assertNull(scheduler.claimApprovalExecution(pendingId))

            assertFalse(scheduler.cancel(executingId))
            assertEquals(
                OwnerScheduleStatus.APPROVAL_EXECUTING,
                store.find(executingId)?.status
            )
        } finally {
            store.remove(pendingId)
            store.remove(executingId)
        }
    }

    @Test
    fun processDeathDuringClaimIsRecoveredWithoutReplayingWork() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = EncryptedOwnerScheduleStore(context)
        val scheduler = OwnerTaskScheduler(context, store)
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        val task = OwnerScheduledTask(
            id = id,
            command = "Apply a one-time external update.",
            runAtEpochMillis = now + 60_000L,
            intervalMillis = null,
            requiresNetwork = true,
            enabled = true,
            status = OwnerScheduleStatus.SCHEDULED,
            createdAtEpochMillis = now
        )
        store.put(task)
        try {
            store.update(id) {
                it.copy(status = OwnerScheduleStatus.AWAITING_APPROVAL, enabled = false)
            }
            assertNotNull(scheduler.claimApprovalExecution(id))
            assertEquals(OwnerScheduleStatus.APPROVAL_EXECUTING, store.find(id)?.status)

            // Simulate a fresh app process after the approved side effect might have started.
            val restartedScheduler = OwnerTaskScheduler(context, EncryptedOwnerScheduleStore(context))
            assertEquals(1, restartedScheduler.reconcileInterruptedApprovalExecutions())
            val recovered = requireNotNull(store.find(id))
            assertEquals(OwnerScheduleStatus.NEEDS_REVIEW, recovered.status)
            assertFalse(recovered.enabled)
            assertEquals(0, restartedScheduler.reconcileInterruptedApprovalExecutions())
        } finally {
            store.remove(id)
        }
    }

    @Test
    fun scheduledApprovalCanBeClaimedOnlyOnceAndAmbiguousResultStops() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = EncryptedOwnerScheduleStore(context)
        val scheduler = OwnerTaskScheduler(context, store)
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        val task = OwnerScheduledTask(
            id = id,
            command = "Create a report and wait for owner approval before publishing.",
            runAtEpochMillis = now + 60_000L,
            intervalMillis = null,
            requiresNetwork = true,
            enabled = true,
            status = OwnerScheduleStatus.SCHEDULED,
            createdAtEpochMillis = now
        )
        store.put(task)
        try {
            store.update(id) { it.copy(status = OwnerScheduleStatus.RUNNING) }
            assertTrue(
                scheduler.markAwaitingApproval(
                    id,
                    "The exact publishing action is waiting for owner approval."
                )
            )
            assertEquals(
                OwnerScheduleStatus.AWAITING_APPROVAL,
                requireNotNull(store.find(id)).status
            )

            val claimed = scheduler.claimApprovalExecution(id)
            assertNotNull(claimed)
            assertEquals(OwnerScheduleStatus.APPROVAL_EXECUTING, claimed?.status)
            assertNull("A second claim must not execute the approved side effect again.",
                scheduler.claimApprovalExecution(id))

            // A missing independent execution receipt is a review state, never success.
            val final = scheduler.recordApprovalOutcome(id, null)
            assertEquals(OwnerScheduleStatus.NEEDS_REVIEW, final.status)
            assertFalse(final.enabled)
        } finally {
            store.remove(id)
        }
    }
}
