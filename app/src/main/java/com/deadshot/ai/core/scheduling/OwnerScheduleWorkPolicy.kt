package com.deadshot.ai.core.scheduling

import androidx.work.WorkInfo

/** WorkInfo rows may include old terminal attempts for the same unique-work name. */
internal object OwnerScheduleWorkPolicy {
    fun hasActiveWork(states: Iterable<WorkInfo.State>): Boolean =
        states.any { state ->
            state == WorkInfo.State.ENQUEUED ||
                state == WorkInfo.State.RUNNING ||
                state == WorkInfo.State.BLOCKED
        }
}
