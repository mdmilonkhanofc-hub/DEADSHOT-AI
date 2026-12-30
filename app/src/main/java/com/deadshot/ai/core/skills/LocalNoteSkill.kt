package com.deadshot.ai.core.skills

import com.deadshot.ai.core.data.LocalNoteRepository
import java.security.MessageDigest

/** Real local note handler; it writes to Room and verifies by reading the row back. */
class LocalNoteSkill(private val notes: LocalNoteRepository) : ExecutableSkill {
    override val capabilityId: String = "notes.create"

    override suspend fun healthCheck(): SkillHealthResult =
        SkillHealthResult(SkillAvailability.READY)

    override suspend fun execute(request: SkillExecutionRequest): SkillExecutionResult {
        val note = notes.create(request.payload)
        val readBack = notes.findById(note.id)
        val verified = readBack != null && readBack.id == note.id && readBack.content == request.payload
        if (!verified) {
            return SkillExecutionResult(
                request.taskId, capabilityId, SkillExecutionStatus.FAILED,
                "Room read-back did not match the requested note.", artifactId = note.id
            )
        }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(request.payload.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return SkillExecutionResult(
            request.taskId, capabilityId, SkillExecutionStatus.SUCCEEDED,
            "Local note persisted and read-back verified.",
            artifactId = note.id,
            evidenceReference = "db-readback:note:" + note.id + ":" + digest,
            verified = true
        )
    }
}
