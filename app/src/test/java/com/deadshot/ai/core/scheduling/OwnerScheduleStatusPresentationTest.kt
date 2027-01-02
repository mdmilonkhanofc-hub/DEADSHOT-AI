package com.deadshot.ai.core.scheduling

import org.junit.Assert.assertTrue
import org.junit.Test

class OwnerScheduleStatusPresentationTest {
    @Test
    fun ambiguousOutcomeExplicitlyBlocksBlindRetry() {
        val guidance = OwnerScheduleStatusPresentation.guidance(
            OwnerScheduleStatus.NEEDS_REVIEW,
            requiresNetwork = true
        )
        assertTrue(guidance.contains("আগে external service/device"))
        assertTrue(guidance.contains("blind retry"))
    }

    @Test
    fun offlinePauseRequiresExplicitOwnerResume() {
        val paused = OwnerScheduleStatusPresentation.guidance(
            OwnerScheduleStatus.PAUSED_OFFLINE,
            requiresNetwork = false
        )
        val resume = OwnerScheduleStatusPresentation.guidance(
            OwnerScheduleStatus.NEEDS_OWNER_RESUME,
            requiresNetwork = false
        )
        assertTrue(paused.contains("Owner Resume"))
        assertTrue(resume.contains("Owner-কে Resume"))
    }

    @Test
    fun networkWaitDoesNotClaimImmediateExecution() {
        val guidance = OwnerScheduleStatusPresentation.guidance(
            OwnerScheduleStatus.WAITING_FOR_NETWORK,
            requiresNetwork = true
        )
        assertTrue(guidance.contains("WorkManager"))
        assertTrue(guidance.contains("চেষ্টা করবে"))
    }

    @Test
    fun scheduledTaskExplainsItsOfflineDependency() {
        val guidance = OwnerScheduleStatusPresentation.guidance(
            OwnerScheduleStatus.SCHEDULED,
            requiresNetwork = false
        )
        assertTrue(guidance.contains("Local Brain"))
    }
}
