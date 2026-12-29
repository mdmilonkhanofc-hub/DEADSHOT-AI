package com.deadshot.ai.core.skills

import com.deadshot.ai.core.brain.BrainTask
import com.deadshot.ai.core.workflow.CreatorProjectHistoryStore
import com.deadshot.ai.core.workflow.CreatorProjectRecord
import java.io.File
import kotlinx.coroutines.CancellationException

/**
 * Real encrypted Creator project-history adapter.
 * It stores scripts, storyboards, metadata and workflow checkpoints; it does
 * not claim to archive rendered MP4/PNG/WAV bytes, which remain in media stores.
 */
class CreatorProjectHistorySkill(
    private val profile: ProfessionalSkillProfile,
    rootDirectory: File,
    protector: com.deadshot.ai.core.workflow.CreatorProjectDataProtector
) : DeadshotSkill {
    override val id: String = profile.id
    override val displayName: String = profile.displayName
    private val store = CreatorProjectHistoryStore(rootDirectory, protector)

    override suspend fun execute(task: BrainTask): Result<String> = try {
        require(task.skillId == id) { "Task skill ID does not match the Creator project-history engine." }
        require(task.instruction.isNotBlank() && task.instruction.length <= MAX_TASK_CHARS) {
            "Project-history instruction is empty or oversized."
        }
        when (ACTION.find(task.instruction)?.groupValues?.get(1)?.uppercase() ?: "SAVE") {
            "SAVE" -> save(task.instruction)
            "LIST" -> list(task.instruction)
            "ARCHIVE" -> mutate(task.instruction) { projectId -> store.archive(projectId) }
            "RESTORE" -> mutate(task.instruction) { projectId -> store.restore(projectId) }
            "DELETE" -> mutate(task.instruction) { projectId -> store.delete(projectId) }
            "PERMANENT_DELETE" -> mutate(task.instruction) { projectId -> store.permanentlyDelete(projectId) }
            "VERSION_HISTORY" -> versions(task.instruction)
            "RESTORE_VERSION" -> restoreVersion(task.instruction)
            else -> throw IllegalArgumentException("Unsupported PROJECT_ACTION.")
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Result.failure(error)
    }

    private fun save(instruction: String): Result<String> {
        val id = projectId(instruction)
        val title = field(TITLE, instruction) ?: throw IllegalArgumentException("PROJECT_TITLE is required.")
        val format = field(FORMAT, instruction) ?: "documentary"
        val topic = field(TOPIC, instruction) ?: throw IllegalArgumentException("PROJECT_TOPIC is required.")
        val status = field(STATUS, instruction) ?: "draft"
        val content = block(PROJECT_CONTENT, instruction)
            ?: dependencyPayload(instruction)
            ?: throw IllegalArgumentException("PROJECT_CONTENT block or completed upstream step output is required.")
        require(content.isNotBlank() && content.length <= MAX_CONTENT_CHARS) {
            "Project content is empty or exceeds the encrypted history limit."
        }
        val existing = store.get(id)
        val result = store.save(
            CreatorProjectRecord(
                id = id,
                title = title.take(160),
                format = format.take(80),
                topic = topic.take(300),
                status = status.take(40),
                content = content.take(MAX_CONTENT_CHARS),
                workflowStateJson = existing?.workflowStateJson
            )
        )
        return Result.success(
            "[ENCRYPTED CREATOR PROJECT SAVED]\n" +
                "ID: ${result.id}\nTitle: ${result.title}\nFormat: ${result.format}\n" +
                "Status: ${result.status}\nContent characters: ${result.content.length}\n" +
                "Updated: ${result.updatedAtEpochMs}\n" +
                "Version snapshots: ${store.versionHistory(id).size}\n" +
                "AES-GCM encrypted in Android app-private storage. Rendered media bytes remain in their dedicated artifact stores."
        )
    }

    private fun list(instruction: String): Result<String> {
        val includeArchived = instruction.contains("INCLUDE_ARCHIVED: true", ignoreCase = true)
        val includeDeleted = instruction.contains("INCLUDE_DELETED: true", ignoreCase = true)
        val projects = store.list(includeArchived, includeDeleted)
        return Result.success(buildString {
            appendLine("[CREATOR PROJECT HISTORY]")
            appendLine("Records: ${projects.size}")
            projects.forEach { project ->
                appendLine(
                    "${project.id} | ${project.title} | ${project.format} | ${project.status} | " +
                        "archived=${project.archived} | deleted=${project.deletedAtEpochMs != null} | updated=${project.updatedAtEpochMs}"
                )
            }
            if (projects.isEmpty()) appendLine("No matching project-history records.")
        })
    }

    private fun mutate(instruction: String, operation: (String) -> Boolean): Result<String> {
        val id = projectId(instruction)
        val changed = operation(id)
        return Result.success(
            if (changed) "Creator project-history action completed for $id. Verify the updated record with PROJECT_ACTION: LIST or SAVE."
            else "No project-history record exists for $id; nothing was changed."
        )
    }

    private fun versions(instruction: String): Result<String> {
        val id = projectId(instruction)
        val history = store.versionHistory(id)
        return Result.success(buildString {
            appendLine("[CREATOR PROJECT VERSION HISTORY]")
            appendLine("Project: $id")
            appendLine("Versions: ${history.size}")
            history.forEach { version ->
                appendLine("${version.id} | ${version.createdAtEpochMs} | ${version.snapshot.title} | ${version.snapshot.content.length} characters")
            }
        })
    }

    private fun restoreVersion(instruction: String): Result<String> {
        val id = projectId(instruction)
        val versionId = field(VERSION_ID, instruction)
            ?: throw IllegalArgumentException("VERSION_ID is required.")
        val restored = store.restoreVersion(id, versionId)
        require(restored) { "Requested project/version snapshot was not found or could not be restored." }
        val current = requireNotNull(store.get(id))
        return Result.success("Restored version $versionId to project $id. New current version is ${current.updatedAtEpochMs}; the previous state was retained in history.")
    }

    private fun projectId(instruction: String): String {
        val id = field(PROJECT_ID, instruction)
            ?: throw IllegalArgumentException("PROJECT_ID is required.")
        require(PROJECT_ID_VALUE.matches(id)) { "Project ID is invalid." }
        return id
    }

    private fun dependencyPayload(instruction: String): String? {
        val marker = "OUTPUT FROM COMPLETED STEP "
        val start = instruction.lastIndexOf(marker)
        if (start < 0) return null
        val lineEnd = instruction.indexOf('\n', start)
        if (lineEnd < 0) return null
        val contentStart = lineEnd + 1
        val next = NEXT_DEPENDENCY.find(instruction, contentStart)?.range?.first ?: instruction.length
        return instruction.substring(contentStart, next).trim().take(MAX_CONTENT_CHARS)
            .takeIf { it.isNotBlank() }
    }

    private fun field(regex: Regex, source: String): String? =
        regex.find(source)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }

    private fun block(name: String, source: String): String? {
        val startMarker = "$name:"
        val endMarker = "END_$name"
        val start = source.indexOf(startMarker)
        if (start < 0) return null
        val contentStart = source.indexOf('\n', start).let { if (it < 0) return null else it + 1 }
        val end = source.indexOf(endMarker, contentStart)
        if (end < 0) return null
        return source.substring(contentStart, end).trim().take(MAX_CONTENT_CHARS)
    }

    private companion object {
        const val MAX_TASK_CHARS = 64_000
        const val MAX_CONTENT_CHARS = 60_000
        val PROJECT_ID = Regex("(?im)^PROJECT_ID:\\s*([A-Za-z0-9._-]{4,64})\\s*$")
        val PROJECT_ID_VALUE = Regex("^[A-Za-z0-9._-]{4,64}$")
        val TITLE = Regex("(?im)^PROJECT_TITLE:\\s*(.{1,160})$")
        val FORMAT = Regex("(?im)^PROJECT_FORMAT:\\s*(.{1,80})$")
        val TOPIC = Regex("(?im)^PROJECT_TOPIC:\\s*(.{1,300})$")
        val STATUS = Regex("(?im)^PROJECT_STATUS:\\s*(.{1,40})$")
        val VERSION_ID = Regex("(?im)^VERSION_ID:\\s*([A-Za-z0-9._-]{8,64})\\s*$")
        val ACTION = Regex("(?im)^PROJECT_ACTION:\\s*(SAVE|LIST|ARCHIVE|RESTORE|DELETE|PERMANENT_DELETE|VERSION_HISTORY|RESTORE_VERSION)\\s*$")
        const val PROJECT_CONTENT = "PROJECT_CONTENT"
        val NEXT_DEPENDENCY = Regex("(?m)^OUTPUT FROM COMPLETED STEP ")
    }
}
