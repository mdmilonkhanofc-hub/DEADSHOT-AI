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
