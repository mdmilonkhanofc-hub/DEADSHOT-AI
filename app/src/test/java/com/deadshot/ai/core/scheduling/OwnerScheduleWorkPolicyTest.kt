package com.deadshot.ai.core.scheduling

import androidx.work.WorkInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnerScheduleWorkPolicyTest {
    @Test
    fun pendingRunningAndBlockedWorkPreventRecoveryReplacement() {
        assertTrue(OwnerScheduleWorkPolicy.hasActiveWork(listOf(WorkInfo.State.ENQUEUED)))
        assertTrue(OwnerScheduleWorkPolicy.hasActiveWork(listOf(WorkInfo.State.RUNNING)))
        assertTrue(OwnerScheduleWorkPolicy.hasActiveWork(listOf(WorkInfo.State.BLOCKED)))
    }

    @Test
    fun terminalHistoryDoesNotBlockRecoveryOfAnUnscheduledJournalRow() {
        assertFalse(
            OwnerScheduleWorkPolicy.hasActiveWork(
                listOf(
                    WorkInfo.State.SUCCEEDED,
                    WorkInfo.State.FAILED,
                    WorkInfo.State.CANCELLED
                )
            )
        )
        assertTrue(
            OwnerScheduleWorkPolicy.hasActiveWork(
                listOf(WorkInfo.State.SUCCEEDED, WorkInfo.State.ENQUEUED)
            )
        )
    }

    @Test
    fun emptyWorkInfoHistoryAllowsMissingScheduleRecovery() {
        assertFalse(OwnerScheduleWorkPolicy.hasActiveWork(emptyList()))
    }
}
