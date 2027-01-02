package com.deadshot.ai.core.browser

/**
 * Extracts date candidates only when a date appears beside an explicit page label.
 * It does not parse relative dates, infer a year, or certify a date as factual.
 * All returned values remain untrusted source-page evidence.
 */
enum class BrowserResearchDateKind {
    PUBLICATION_OR_UPDATE,
    REPORTED_EVENT,
    AMBIGUOUS
}

data class BrowserResearchDateCandidate(
    val kind: BrowserResearchDateKind,
    val dateText: String,
    val context: String
)

object BrowserResearchDateExtractor {
    private const val MAX_CONTEXT_CHARS = 240
    private val datePatterns = listOf(
        Regex("""\b20\d{2}[-/]\d{1,2}[-/]\d{1,2}\b"""),
        Regex(
            """\b(?:Jan(?:uary)?|Feb(?:ruary)?|Mar(?:ch)?|Apr(?:il)?|May|Jun(?:e)?|Jul(?:y)?|Aug(?:ust)?|Sep(?:tember)?|Oct(?:ober)?|Nov(?:ember)?|Dec(?:ember)?)\s+\d{1,2},?\s+20\d{2}\b""",
            RegexOption.IGNORE_CASE
        ),
        Regex(
            """\b\d{1,2}\s+(?:Jan(?:uary)?|Feb(?:ruary)?|Mar(?:ch)?|Apr(?:il)?|May|Jun(?:e)?|Jul(?:y)?|Aug(?:ust)?|Sep(?:tember)?|Oct(?:ober)?|Nov(?:ember)?|Dec(?:ember)?)\s+20\d{2}\b""",
            RegexOption.IGNORE_CASE
        )
    )
    private val publicationLabels = Regex(
        """(?i)\b(published|publication date|date published|posted on|last updated|updated on|updated|modified on)\b"""
    )
    private val eventLabels = Regex(
        """(?i)\b(event date|incident date|date of incident|occurred on|event occurred|happened on|took place on|began on|started on)\b"""
    )

    fun extract(page: String, maxCandidates: Int = 6): List<BrowserResearchDateCandidate> {
        require(maxCandidates in 1..20) { "Date candidate limit must be between one and twenty." }
        if (page.isBlank()) return emptyList()

        val found = LinkedHashMap<String, BrowserResearchDateCandidate>()
        page.lineSequence().forEach { rawLine ->
            if (found.size >= maxCandidates) return@forEach
            val line = rawLine.replace(Regex("""\s+"""), " ").trim()
                .take(MAX_CONTEXT_CHARS * 2)
            if (line.isBlank()) return@forEach
            val dates = datePatterns.flatMap { pattern ->
                pattern.findAll(line).map { match -> match.value }.toList()
            }.distinct()
            if (dates.isEmpty()) return@forEach

            val hasPublicationLabel = publicationLabels.containsMatchIn(line)
            val hasEventLabel = eventLabels.containsMatchIn(line)
            val kind = when {
                hasPublicationLabel && hasEventLabel -> BrowserResearchDateKind.AMBIGUOUS
                hasPublicationLabel -> BrowserResearchDateKind.PUBLICATION_OR_UPDATE
                hasEventLabel -> BrowserResearchDateKind.REPORTED_EVENT
                else -> BrowserResearchDateKind.AMBIGUOUS
            }
            dates.forEach { date ->
                if (found.size < maxCandidates) {
                    val context = line.take(MAX_CONTEXT_CHARS)
                    val candidate = BrowserResearchDateCandidate(kind, date, context)
                    found.putIfAbsent(kind.name + "|" + date.lowercase(), candidate)
                }
            }
        }
        return found.values.toList()
    }
}
