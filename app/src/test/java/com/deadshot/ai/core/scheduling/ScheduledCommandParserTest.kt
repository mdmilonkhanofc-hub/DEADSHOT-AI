package com.deadshot.ai.core.scheduling

import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScheduledCommandParserTest {
    private val zone = ZoneId.of("Asia/Dhaka")
    private val now = Instant.parse("2026-12-29T06:00:00Z")

    @Test fun parsesEnglishRelativeScheduleWithoutChangingTaskText() {
        val result = ScheduledCommandParser.parse(
            "Schedule check my project status in 15 minutes",
            now,
            zone
        )
        assertEquals("check my project status", result?.command)
        assertEquals(now.toEpochMilli() + 15 * 60_000L, result?.runAtEpochMillis)
        assertNull(result?.intervalMillis)
    }

    @Test fun parsesBengaliTomorrowClockAndBengaliDigits() {
        val result = ScheduledCommandParser.parse(
            "আগামীকাল সকাল ৯:৩০: আমার YouTube channel report তৈরি করো",
            now,
            zone
        )
        assertEquals("আমার YouTube channel report তৈরি করো", result?.command)
        assertTrue(result?.requiresNetwork == true)
        val expected = Instant.parse("2026-12-30T03:30:00Z").toEpochMilli()
        assertEquals(expected, result?.runAtEpochMillis)
    }

    @Test fun parsesDailyRecurringSchedule() {
        val result = ScheduledCommandParser.parse(
            "প্রতিদিন সকাল ৯টায়: আমার local notes backup audit করো",
            now,
            zone
        )
        assertEquals("আমার local notes backup audit করো", result?.command)
        assertEquals(24L * 60L * 60L * 1000L, result?.intervalMillis)
    }

    @Test fun parsesAbsoluteDateAndClock() {
        val result = ScheduledCommandParser.parse(
            "schedule run local backup at 2026-12-30 09:00",
            now,
            zone
        )
        assertEquals("run local backup", result?.command)
        assertEquals(
            Instant.parse("2026-12-30T03:00:00Z").toEpochMilli(),
            result?.runAtEpochMillis
        )
    }

    @Test fun parsesTomorrowScheduleAndRejectsAmbiguousCommands() {
        val tomorrow = ScheduledCommandParser.parse("tomorrow at 09:00: review my notes", now, zone)
        assertEquals("review my notes", tomorrow?.command)
        assertNull(ScheduledCommandParser.parse("Create a note: buy groceries tomorrow", now, zone))
        assertNull(ScheduledCommandParser.parse("Schedule this later", now, zone))
    }

    @Test fun relativeRemoteTaskRequiresNetworkConstraint() {
        val result = ScheduledCommandParser.parse(
            "in 20 minutes: search the web for current Android release notes",
            now,
            zone
        )
        assertTrue(result?.requiresNetwork == true)
        assertFalse(result?.command.isNullOrBlank())
    }
}
