package com.deadshot.ai.core.character

/**
 * A host-resolved research record that has already passed the owner's evidence review.
 * Model-generated evidence IDs and free-form URLs are never accepted as this type.
 */
data class DebateEvidenceSource(
    val evidenceId: String,
    val projectId: String,
    val claimText: String,
    val sourceTitle: String,
    val sourceUrl: String,
    val supportingExcerpt: String,
    val publishedDate: String?,
    val reviewedBy: String? = null,
    val reviewedAtEpochMillis: Long? = null
) {
    init {
        require(evidenceId.matches(Regex("[A-Za-z0-9_-]{1,64}")))
        require(projectId.matches(Regex("[A-Za-z0-9._-]{4,64}")))
        require(claimText.isNotBlank() && claimText.length <= 4_000)
        require(sourceTitle.isNotBlank() && sourceTitle.length <= 500)
        require(sourceUrl.startsWith("https://"))
        require(supportingExcerpt.isNotBlank() && supportingExcerpt.length <= 10_000)
    }
}

/** Resolves only persisted, owner-reviewed source records. */
fun interface DebateEvidenceResolver {
    fun resolve(evidenceId: String): DebateEvidenceSource?
}
