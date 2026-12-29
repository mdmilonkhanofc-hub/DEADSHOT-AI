package com.deadshot.ai.core.skills

import com.deadshot.ai.core.brain.BrainTask
import com.deadshot.ai.core.media.CreatorIndependentMediaQa
import kotlinx.coroutines.CancellationException
import java.io.File

/** Independently reopens and probes a real MP4; it never trusts an encoder's own success message. */
class CreatorMediaQualitySkill(
    private val profile: ProfessionalSkillProfile,
    private val projectsRoot: File,
    private val qa: CreatorIndependentMediaQa = CreatorIndependentMediaQa()
) : DeadshotSkill {
    override val id: String = profile.id
    override val displayName: String = profile.displayName

    override suspend fun execute(task: BrainTask): Result<String> = try {
        require(task.skillId == id) { "Task skill ID does not match the media QA engine." }
        require(task.instruction.isNotBlank() && task.instruction.length <= MAX_TASK_CHARS) {
            "Media QA task is empty or oversized."
        }
        val rawPath = MP4_PATH.find(task.instruction)?.groupValues?.get(1)?.trim()
            ?: OUTPUT_PATH.findAll(task.instruction).lastOrNull()?.groupValues?.get(1)?.trim()
            ?: throw IllegalArgumentException("A real MP4_PATH or upstream Output: artifact path is required.")
        val root = projectsRoot.canonicalFile
        val file = File(rawPath).canonicalFile
        require(file.path.startsWith(root.path + File.separator)) {
            "Media QA may inspect only media files inside DEADSHOT's private Creator project storage."
        }
        require(file.isFile && file.extension.equals("mp4", ignoreCase = true)) {
            "The requested media artifact is not a readable MP4 file."
        }

        val receipt = qa.inspectStandalone(file)
        val status = if (receipt.passed) "PASS" else "HOLD"
        Result.success(buildString {
            appendLine("[INDEPENDENT MEDIA QUALITY REPORT]")
            appendLine("Status: $status")
            appendLine("File: ${receipt.file.canonicalPath}")
            appendLine("Bytes: ${receipt.file.length()}")
            appendLine("SHA-256: ${receipt.sha256}")
            appendLine("Checks passed: ${receipt.checks.size}")
            receipt.checks.forEach { appendLine("PASS · $it") }
            appendLine("Issues: ${receipt.issues.size}")
            receipt.issues.forEach { appendLine("FAIL · ${it.code}: ${it.message}") }
            appendLine("Scope: container/codec/dimensions/duration/frame-rate/audio format only; this does not claim visual storytelling, factual or copyright approval.")
        })
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Result.failure(error)
    }

    private companion object {
        const val MAX_TASK_CHARS = 8_000
        val MP4_PATH = Regex("(?im)^MP4_PATH:\\s*(.+\\.mp4)\\s*$")
        val OUTPUT_PATH = Regex("(?im)^Output:\\s*(.+\\.mp4)\\s*$")
    }
}
