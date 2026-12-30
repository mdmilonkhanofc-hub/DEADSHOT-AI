package com.deadshot.ai.core.skills

import com.deadshot.ai.core.brain.BrainTask
import com.deadshot.ai.core.scheduling.OwnerScheduledTask
import com.deadshot.ai.core.scheduling.OwnerScheduleStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.OffsetDateTime

class PersonalScheduleSkillTest {
    private val backend = FakeBackend()
    private val skill = PersonalScheduleSkill(
        ProfessionalSkillCatalog.find("personal_schedule_engine")!!,
        backend
    )

    @Test fun listIsReadOnlyAndDoesNotRequireApproval() = runBlocking {
        val task = task("SCHEDULE_ACTION: LIST", approved = false)
        assertFalse(skill.requiresOwnerApproval(task))
        assertTrue(skill.execute(task).isSuccess)
    }

    @Test fun createRequiresApprovalAndPersistsTheExactCommand() = runBlocking {
        val runAt = OffsetDateTime.now().plusMinutes(30).withNano(0).toString()
        val instruction = "SCHEDULE_ACTION: CREATE\n" +
            "RUN_AT_ISO: " + runAt + "\n" +
            "SCHEDULE_COMMAND:\nReview the project report\nEND_SCHEDULE_COMMAND\n"
        val blocked = task(instruction, approved = false)
        assertTrue(skill.requiresOwnerApproval(blocked))
        assertTrue(skill.execute(blocked).isFailure)

        val approved = task(instruction, approved = true)
        val result = skill.execute(approved)
        assertTrue(result.isSuccess)
        assertEquals("Review the project report", backend.lastCommand)
        assertTrue(result.getOrThrow().contains(backend.lastId))
    }

    @Test fun cancelRequiresApprovalAndAnExistingTask() = runBlocking {
        backend.create("Reminder", System.currentTimeMillis() + 60_000L, null, false)
        val blocked = task("SCHEDULE_ACTION: CANCEL\nSCHEDULE_ID: " + backend.lastId, approved = false)
        assertTrue(skill.requiresOwnerApproval(blocked))
        assertTrue(skill.execute(blocked).isFailure)

        val approved = task("SCHEDULE_ACTION: CANCEL\nSCHEDULE_ID: " + backend.lastId, approved = true)
        assertTrue(skill.execute(approved).isSuccess)
        assertFalse(backend.cancelledId.isNullOrBlank())
    }

    @Test fun rejectsMissingTimezoneMalformedIntervalsAndPastTimes() = runBlocking {
        val missingTimezone = task(
            "SCHEDULE_ACTION: CREATE\nRUN_AT_ISO: 2027-01-01T09:00:00\n" +
                "SCHEDULE_COMMAND:\nReminder\nEND_SCHEDULE_COMMAND",
            approved = true
        )
        assertTrue(skill.execute(missingTimezone).isFailure)

        val tooFrequent = task(
            "SCHEDULE_ACTION: CREATE\nRUN_AT_ISO: " +
                OffsetDateTime.now().plusMinutes(30).withNano(0) +
                "\nINTERVAL_MINUTES: 5\nSCHEDULE_COMMAND:\nReminder\nEND_SCHEDULE_COMMAND",
            approved = true
        )
        assertTrue(skill.execute(tooFrequent).isFailure)

        val malformed = task(
            "SCHEDULE_ACTION: CREATE\nRUN_AT_ISO: " +
                OffsetDateTime.now().plusMinutes(30).withNano(0) +
                "\nINTERVAL_MINUTES: not-a-number\nSCHEDULE_COMMAND:\nReminder\nEND_SCHEDULE_COMMAND",
            approved = true
        )
        assertTrue(skill.execute(malformed).isFailure)

        val past = task(
            "SCHEDULE_ACTION: CREATE\nRUN_AT_ISO: 2020-01-01T09:00:00+06:00\n" +
                "SCHEDULE_COMMAND:\nReminder\nEND_SCHEDULE_COMMAND",
            approved = true
        )
        assertTrue(skill.execute(past).isFailure)

        val ambiguousAction = task(
            "SCHEDULE_ACTION: LIST\nSCHEDULE_ACTION: CREATE",
            approved = true
        )
        assertTrue(skill.requiresOwnerApproval(ambiguousAction))
        assertTrue(skill.execute(ambiguousAction).isFailure)

        val invalidNetwork = task(
            "SCHEDULE_ACTION: CREATE\nRUN_AT_ISO: " +
                OffsetDateTime.now().plusMinutes(30).withNano(0) +
                "\nREQUIRES_NETWORK: maybe\nSCHEDULE_COMMAND:\nReminder\nEND_SCHEDULE_COMMAND",
            approved = true
        )
        assertTrue(skill.execute(invalidNetwork).isFailure)
    }

    private fun task(instruction: String, approved: Boolean) = BrainTask(
        id = "schedule-test",
        instruction = instruction,
        skillId = "personal_schedule_engine",
        ownerApproved = approved
    )

    private class FakeBackend : PersonalScheduleBackend {
        var lastCommand = ""
        val lastId = "schedule-12345678"
        var cancelledId: String? = null
        private val records = mutableListOf<OwnerScheduledTask>()

        override suspend fun create(
            command: String,
            runAtEpochMillis: Long,
            intervalMillis: Long?,
            requiresNetwork: Boolean
        ): OwnerScheduledTask {
            lastCommand = command
            val record = OwnerScheduledTask(
                id = lastId,
                command = command,
                runAtEpochMillis = runAtEpochMillis,
                intervalMillis = intervalMillis,
                requiresNetwork = requiresNetwork,
                enabled = true,
                status = OwnerScheduleStatus.SCHEDULED,
                createdAtEpochMillis = System.currentTimeMillis()
            )
            records.removeAll { it.id == lastId }
            records += record
            return record
        }

        override suspend fun list(): List<OwnerScheduledTask> = records.toList()

        override suspend fun cancel(id: String): Boolean {
            val record = records.firstOrNull { it.id == id && it.enabled } ?: return false
            cancelledId = id
            records.remove(record)
            return true
        }
    }
}
