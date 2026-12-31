package com.deadshot.ai.core.skills

import com.deadshot.ai.core.brain.BrainTask
import com.deadshot.ai.core.scheduling.OwnerScheduledTask
import kotlinx.coroutines.CancellationException
import java.time.Instant
import java.time.OffsetDateTime

/** Narrow host contract around encrypted WorkManager-backed owner scheduling. */
interface PersonalScheduleBackend {
    suspend fun create(
        command: String,
        runAtEpochMillis: Long,
        intervalMillis: Long?,
        requiresNetwork: Boolean
    ): OwnerScheduledTask
    suspend fun list(): List<OwnerScheduledTask>
    suspend fun cancel(id: String): Boolean
}

/**
 * Native app-owned scheduling engine. It does not write to Google Calendar.
 * Sensitive scheduled workflow steps still require approval when they run.
 */
class PersonalScheduleSkill(
    private val profile: ProfessionalSkillProfile,
    private val backend: PersonalScheduleBackend
) : DeadshotSkill {
    override val id: String = profile.id
    override val displayName: String = profile.displayName

    override fun requiresOwnerApproval(task: BrainTask): Boolean {
        val actions = SCHEDULE_ACTION.findAll(task.instruction).toList()
        return actions.size != 1 ||
            actions.single().groupValues.getOrNull(1)?.uppercase() != "LIST"
    }

    override suspend fun execute(task: BrainTask): Result<String> = try {
        require(task.skillId == id) { "Task skill ID does not match the Personal Schedule engine." }
        require(task.instruction.length <= MAX_TASK_CHARS) { "Schedule request is too large." }
        val actionMatches = SCHEDULE_ACTION.findAll(task.instruction).toList()
        require(actionMatches.size == 1) {
            "Specify exactly one SCHEDULE_ACTION: LIST, CREATE or CANCEL."
        }
        val action = actionMatches.single().groupValues[1].uppercase()
        when (action) {
            "LIST" -> Result.success(renderList(backend.list()))
            "CREATE" -> {
                require(task.ownerApproved) {
                    "Creating a scheduled workflow requires approval of the exact schedule and command."
                }
                val runAtValue = field(RUN_AT, task.instruction)
                    ?: throw IllegalArgumentException("RUN_AT_ISO must include an explicit UTC offset.")
                val runAtEpochMillis = OffsetDateTime.parse(runAtValue).toInstant().toEpochMilli()
                require(runAtEpochMillis > System.currentTimeMillis() + MINIMUM_LEAD_TIME_MILLIS) {
                    "The scheduled run time must be at least five seconds in the future."
                }
                val commandMatches = SCHEDULE_COMMAND.findAll(task.instruction).toList()
                require(commandMatches.size == 1) {
                    "Exactly one SCHEDULE_COMMAND ... END_SCHEDULE_COMMAND block is required."
                }
                val commandMatch = commandMatches.single()
                val command = commandMatch.groupValues.getOrNull(1)?.trim().orEmpty()
                require(command.isNotBlank() && command.length <= MAX_COMMAND_CHARS) {
                    "The scheduled owner command is empty or too long."
                }
                val intervalMatches = INTERVAL_LINE.findAll(task.instruction).toList()
                require(intervalMatches.size <= 1) { "INTERVAL_MINUTES must be specified at most once." }
                val rawInterval = intervalMatches.singleOrNull()?.groupValues?.get(1)?.trim()
                require(rawInterval == null || rawInterval.matches(Regex("\\d+"))) {
                    "INTERVAL_MINUTES must be a positive whole number."
                }
                val intervalMinutes = rawInterval?.toLongOrNull()
                require(rawInterval == null || intervalMinutes != null) {
                    "INTERVAL_MINUTES is outside the supported integer range."
                }
                val intervalMillis = intervalMinutes?.let {
                    require(it >= MINIMUM_REPEAT_MINUTES) {
                        "WorkManager repeating tasks must be at least 15 minutes apart."
                    }
                    Math.multiplyExact(it, MILLIS_PER_MINUTE)
                }
                val networkMatches = NETWORK_LINE.findAll(task.instruction).toList()
                require(networkMatches.size <= 1) { "REQUIRES_NETWORK must be specified at most once." }
                val networkValue = networkMatches.singleOrNull()?.groupValues?.get(1)?.trim()?.lowercase()
                val requiresNetwork = when (networkValue) {
                    null, "false" -> false
                    "true" -> true
                    else -> throw IllegalArgumentException("REQUIRES_NETWORK must be true or false.")
                }
                val created = backend.create(command, runAtEpochMillis, intervalMillis, requiresNetwork)
                Result.success(
                    "[APP-OWNED SCHEDULE CREATED]\n" +
                        "Schedule ID: " + created.id + "\n" +
                        "Run at: " + Instant.ofEpochMilli(created.runAtEpochMillis) + "\n" +
                        "Status: " + created.status.name + "\n" +
                        "Network required: " + created.requiresNetwork + "\n" +
                        "Command approved for scheduling:\n" + created.command.take(MAX_COMMAND_PREVIEW_CHARS) + "\n" +
                        "The scheduled command is encrypted at rest. Sensitive workflow steps require fresh approval when they execute."
                )
            }
            "CANCEL" -> {
                require(task.ownerApproved) { "Cancelling a scheduled workflow requires owner approval." }
                val id = field(SCHEDULE_ID, task.instruction)
                    ?: throw IllegalArgumentException("SCHEDULE_ID is required.")
                require(id.matches(SCHEDULE_ID_VALUE)) { "Schedule ID is invalid." }
                require(backend.cancel(id)) { "The schedule was not found or is no longer cancellable." }
                Result.success("[APP-OWNED SCHEDULE CANCELLED]\nSchedule ID: " + id)
            }
            else -> throw IllegalArgumentException("Unsupported schedule action.")
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Result.failure(failure)
    }

    private fun renderList(tasks: List<OwnerScheduledTask>): String {
        if (tasks.isEmpty()) return "[APP-OWNED SCHEDULES]\nNo scheduled workflows are currently stored."
        return buildString {
            appendLine("[APP-OWNED SCHEDULES]")
            tasks.forEach { item ->
                appendLine(
                    item.id + " | " + item.status.name + " | runAt=" +
                        Instant.ofEpochMilli(item.runAtEpochMillis) +
                        " | enabled=" + item.enabled +
                        " | network=" + item.requiresNetwork
                )
            }
        }
    }

    private fun field(regex: Regex, source: String): String? {
        val matches = regex.findAll(source).toList()
        require(matches.size <= 1) { "A schedule field was supplied more than once." }
        return matches.singleOrNull()?.groupValues?.getOrNull(1)?.trim()?.takeIf(String::isNotBlank)
    }

    private companion object {
        const val MAX_TASK_CHARS = 24_000
        const val MAX_COMMAND_CHARS = 12_000
        const val MAX_COMMAND_PREVIEW_CHARS = 1_000
        const val MINIMUM_LEAD_TIME_MILLIS = 5_000L
        const val MINIMUM_REPEAT_MINUTES = 15L
        const val MILLIS_PER_MINUTE = 60_000L
        val SCHEDULE_ACTION = Regex("(?im)^SCHEDULE_ACTION:\\s*(LIST|CREATE|CANCEL)\\s*$")
        val RUN_AT = Regex("(?im)^RUN_AT_ISO:\\s*(.+?)\\s*$")
        val INTERVAL_LINE = Regex("(?im)^INTERVAL_MINUTES:\\s*(.*?)\\s*$")
        val NETWORK_LINE = Regex("(?im)^REQUIRES_NETWORK:\\s*(.*?)\\s*$")
        val SCHEDULE_ID = Regex("(?im)^SCHEDULE_ID:\\s*([A-Za-z0-9._-]{8,80})\\s*$")
        val SCHEDULE_ID_VALUE = Regex("^[A-Za-z0-9._-]{8,80}$")
        val SCHEDULE_COMMAND = Regex("(?s)SCHEDULE_COMMAND:\\s*(.*?)\\s*END_SCHEDULE_COMMAND")
    }
}
