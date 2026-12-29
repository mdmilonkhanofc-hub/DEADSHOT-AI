package com.deadshot.ai.core.research

import com.deadshot.ai.core.character.DebateEvidenceResolver
import com.deadshot.ai.core.character.DebateEvidenceSource
import com.deadshot.ai.core.media.CreatorResearchEvidenceLedger
import java.io.File

/**
 * Reads the same durable creator-project evidence ledger used by research intake.
 * A claim is visible to Debate only after an explicit owner VERIFIED review.
 */
class CreatorResearchDebateEvidenceResolver(
    private val projectsRoot: File
) : DebateEvidenceResolver {
    override fun resolve(evidenceId: String): DebateEvidenceSource? {
        if (!EVIDENCE_ID.matches(evidenceId)) return null
        val projects = projectsRoot.listFiles()
            .orEmpty()
            .asSequence()
            .filter { it.isDirectory && PROJECT_ID.matches(it.name) }
            .sortedBy { it.name }
        val matches = projects.mapNotNull { project ->
            CreatorResearchEvidenceLedger(project).findVerified(evidenceId)?.let { record ->
                DebateEvidenceSource(
                    evidenceId = record.claimId,
                    projectId = project.name,
                    claimText = record.claimText,
                    sourceTitle = record.sourceTitle,
                    sourceUrl = record.sourceUrl,
                    supportingExcerpt = record.supportingExcerpt,
                    publishedDate = record.publishedDate,
                    reviewedBy = record.reviewedBy,
                    reviewedAtEpochMillis = record.reviewedAtEpochMillis
                )
            }
        }
        // The claim ID is project-local in the current ledger. Refuse ambiguous
        // IDs instead of silently choosing whichever project sorts first.
        return matches.singleOrNull()
    }

    private companion object {
        val EVIDENCE_ID = Regex("^[A-Za-z0-9_-]{1,64}$")
        val PROJECT_ID = Regex("^[A-Za-z0-9._-]{4,64}$")
    }
}
