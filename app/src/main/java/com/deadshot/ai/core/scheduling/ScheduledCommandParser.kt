package com.deadshot.ai.core.scheduling

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

data class ScheduledCommandIntent(
    val command: String,
    val runAtEpochMillis: Long,
    val intervalMillis: Long?,
    val requiresNetwork: Boolean
)

/**
 * Deterministic schedule wrapper parser. It never rewrites the user's task:
 * only an exact schedule expression is removed; the remaining command is kept
 * byte-for-byte after trimming and is stored encrypted by EncryptedOwnerScheduleStore.
 *
 * Supported explicit forms:
 *   schedule <command> at yyyy-MM-dd HH:mm
 *   schedule <command> in 15 minutes
 *   tomorrow 09:30: <command>
 *   আগামীকাল সকাল ৯:৩০: <command>
 *   every day at 09:00: <command>
 *   প্রতিদিন সকাল ৯টায়: <command>
 */
object ScheduledCommandParser {
    fun parse(
        raw: String,
        now: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault()
    ): ScheduledCommandIntent? {
        val value = raw.trim()
        if (value.isBlank() || value.length > 12_500) return null
        val localNow = LocalDateTime.ofInstant(now, zone)

        parseDaily(value, localNow, zone)?.let { return it }
        parseRelative(value, now)?.let { return it }
        parseAbsoluteSuffix(value, now, zone)?.let { return it }
        parseDayPrefix(value, localNow, zone)?.let { return it }
        return null
    }

    private fun parseRelative(value: String, now: Instant): ScheduledCommandIntent? {
        val suffix = Regex(
            """(?is)^(?:schedule|please schedule|শিডিউল(?: করো| করুন)?)[\s:,-]*(.+?)\s+(?:in|after|পরে)\s+([0-9০-৯]+)\s*(minutes?|mins?|hours?|hrs?|days?|মিনিট|ঘণ্টা|ঘন্টা|দিন)\s*[.!।]?$"""
        ).find(value)
        val prefix = Regex(
            """(?is)^(?:in|after|পরে)\s+([0-9০-৯]+)\s*(minutes?|mins?|hours?|hrs?|days?|মিনিট|ঘণ্টা|ঘন্টা|দিন)\s*[:：—-]\s*(.+)$"""
        ).find(value)

        val command: String
        val amount: Long
        val unit: String
        if (suffix != null) {
            command = suffix.groupValues[1].trim()
            amount = parseDigits(suffix.groupValues[2])?.toLongOrNull() ?: return null
            unit = suffix.groupValues[3].lowercase(Locale.ROOT)
        } else if (prefix != null) {
            command = prefix.groupValues[3].trim()
            amount = parseDigits(prefix.groupValues[1])?.toLongOrNull() ?: return null
            unit = prefix.groupValues[2].lowercase(Locale.ROOT)
        } else return null

        if (command.isBlank() || amount !in 1L..365L) return null
        val multiplier = when {
            unit.startsWith("min") || unit == "mins" || unit == "মিনিট" -> 60_000L
            unit.startsWith("hour") || unit.startsWith("hr") || unit == "ঘণ্টা" || unit == "ঘন্টা" -> 3_600_000L
            else -> 86_400_000L
        }
        val runAt = now.toEpochMilli() + amount * multiplier
        if (runAt <= now.toEpochMilli()) return null
        return intent(command, runAt, null)
    }

    private fun parseAbsoluteSuffix(value: String, now: Instant, zone: ZoneId): ScheduledCommandIntent? {
        val match = Regex(
            """(?is)^(?:schedule|please schedule|শিডিউল(?: করো| করুন)?)[\s:,-]*(.+?)\s+(?:at|on|তারিখে|সময়|সময়ে)\s+(\d{4}-\d{2}-\d{2})[T ](\d{1,2}:\d{2})\s*[.!।]?$"""
        ).find(value) ?: return null
        val command = match.groupValues[1].trim()
        val date = runCatching { LocalDate.parse(match.groupValues[2]) }.getOrNull() ?: return null
        val time = parseClock(match.groupValues[3]) ?: return null
        val runAt = date.atTime(time).atZone(zone).toInstant().toEpochMilli()
        if (runAt <= now.toEpochMilli()) return null
        return intent(command, runAt, null)
    }

    private fun parseDayPrefix(
        value: String,
        now: LocalDateTime,
        zone: ZoneId
    ): ScheduledCommandIntent? {
        val match = Regex(
            """(?is)^(?:schedule\s+)?(today|tomorrow|পরশু|আগামীকাল|আজ)\s+(?:at\s+)?((?:(?:সকাল|দুপুর|বিকাল|বিকেলে|সন্ধ্যা|রাত|morning|afternoon|evening|night)\s*)?[0-9০-৯]{1,2}(?::[0-9০-৯]{2})?\s*(?:am|pm|টা|টায়|টায়)?)\s*[:：—-]\s*(.+)$"""
        ).find(value) ?: return null
        val day = match.groupValues[1].lowercase(Locale.ROOT)
        val clock = parseClock(match.groupValues[2]) ?: return null
        val command = match.groupValues[3].trim()
        val date = when (day) {
            "today", "আজ" -> now.toLocalDate()
            "tomorrow", "আগামীকাল" -> now.toLocalDate().plusDays(1)
            else -> now.toLocalDate().plusDays(2)
        }
        val runAt = date.atTime(clock).atZone(zone).toInstant().toEpochMilli()
        if (runAt <= now.atZone(zone).toInstant().toEpochMilli()) return null
        return intent(command, runAt, null)
    }

    private fun parseDaily(
        value: String,
        now: LocalDateTime,
        zone: ZoneId
    ): ScheduledCommandIntent? {
        val match = Regex(
            """(?is)^(?:every day|daily|প্রতিদিন)\s+(?:at\s+)?((?:(?:সকাল|দুপুর|বিকাল|বিকেলে|সন্ধ্যা|রাত|morning|afternoon|evening|night)\s*)?[0-9০-৯]{1,2}(?::[0-9০-৯]{2})?\s*(?:am|pm|টা|টায়|টায়)?)\s*[:：—-]\s*(.+)$"""
        ).find(value) ?: return null
        val clock = parseClock(match.groupValues[1]) ?: return null
        val command = match.groupValues[2].trim()
        var next = now.toLocalDate().atTime(clock)
        if (!next.isAfter(now)) next = next.plusDays(1)
        val runAt = next.atZone(zone).toInstant().toEpochMilli()
        return intent(command, runAt, 24L * 60L * 60L * 1000L)
    }

    private fun parseClock(raw: String): LocalTime? {
        val normalized = parseDigits(raw.trim().lowercase(Locale.ROOT))
        val match = Regex(
            """(?is)^(সকাল|দুপুর|বিকাল|বিকেলে|সন্ধ্যা|রাত|morning|afternoon|evening|night)?\s*(\d{1,2})(?::(\d{2}))?\s*(am|pm|টা|টায়|টায়)?$"""
        ).find(normalized) ?: return runCatching { LocalTime.parse(normalized) }.getOrNull()
        var hour = match.groupValues[2].toIntOrNull() ?: return null
        val minute = match.groupValues[3].takeIf { it.isNotBlank() }?.toIntOrNull() ?: 0
        val period = match.groupValues[1]
        val suffix = match.groupValues[4]
        if (minute !in 0..59 || hour !in 1..24) return null
        when {
            suffix == "pm" || period in setOf("দুপুর", "বিকাল", "বিকেলে", "সন্ধ্যা", "রাত", "afternoon", "evening", "night") ->
                if (hour in 1..11) hour += 12
            suffix == "am" || period in setOf("সকাল", "morning") ->
                if (hour == 12) hour = 0
        }
        if (hour == 24 && minute != 0) return null
        return runCatching { LocalTime.of(hour % 24, minute) }.getOrNull()
    }

    private fun intent(command: String, runAt: Long, interval: Long?) : ScheduledCommandIntent? {
        if (command.isBlank() || command.length > OwnerTaskScheduler.MAX_COMMAND_CHARS) return null
        val remote = Regex(
            """(?i)\b(online|internet|web|website|search|research|youtube|google|github|mcp|cloud|upload|download)\b|(?:ইউটিউব|গুগল|অনলাইনে|ইন্টারনেট|ওয়েব|ওয়েব|গবেষণা|আপলোড|ডাউনলোড)"""
        ).containsMatchIn(command)
        return ScheduledCommandIntent(command, runAt, interval, remote)
    }

    private fun parseDigits(value: String): String {
        val bengali = "০১২৩৪৫৬৭৮৯"
        return buildString(value.length) {
            value.forEach { char ->
                val index = bengali.indexOf(char)
                append(if (index >= 0) ('0'.code + index).toChar() else char)
            }
        }
    }
}
