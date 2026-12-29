package com.deadshot.ai.core.character

data class CharacterProfile(
    val characterId: String,
    val speakerId: String,
    val voiceProfileId: String,
    val personaStyle: String,
    val evidenceRole: String,
    val avatarAssetId: String?
) {
    init {
        require(characterId.matches(Regex("[a-z][a-z0-9._-]{1,63}")))
        require(speakerId.isNotBlank())
        require(voiceProfileId.isNotBlank())
        require(personaStyle.isNotBlank())
        require(evidenceRole.isNotBlank())
    }
}

/** Only real, registered profiles may appear in a Debate or Board roster. */
class CharacterRegistry(initial: List<CharacterProfile> = builtIns()) {
    private val profiles = LinkedHashMap<String, CharacterProfile>()

    init {
        initial.forEach { profile ->
            require(profiles.putIfAbsent(profile.characterId, profile) == null) {
                "Character IDs must be unique."
            }
            require(profiles.values.count { it.speakerId == profile.speakerId } == 1) {
                "Speaker IDs must be unique."
            }
        }
    }

    @Synchronized fun register(profile: CharacterProfile) {
        require(profiles[profile.characterId] == null) { "Character already registered." }
        require(profiles.values.none { it.speakerId == profile.speakerId }) { "Speaker ID already registered." }
        profiles[profile.characterId] = profile
    }

    @Synchronized fun find(characterId: String): CharacterProfile? = profiles[characterId]
    @Synchronized fun all(): List<CharacterProfile> = profiles.values.toList()

    companion object {
        fun builtIns() = listOf(
            CharacterProfile(
                "normal", "speaker.normal", "voice.bn-BD.normal",
                "সহযোগী, স্বাভাবিক, সংক্ষিপ্ত ও স্পষ্ট",
                "প্রধান সহায়ক ও synthesis", null
            ),
            CharacterProfile(
                "dark", "speaker.dark", "voice.bn-BD.dark",
                "সমালোচনামূলক, সতর্ক, সরাসরি ও counterargument-কেন্দ্রিক",
                "সমালোচক ও counterargument", null
            ),
            CharacterProfile(
                "researcher", "speaker.researcher", "voice.bn-BD.researcher",
                "তথ্যনির্ভর, পদ্ধতিগত, source ও uncertainty সচেতন",
                "গবেষণা, উৎস ও প্রমাণ", null
            ),
            CharacterProfile(
                "historian", "speaker.historian", "voice.bn-BD.historian",
                "ঐতিহাসিক প্রেক্ষাপট, সময়রেখা ও ধারাবাহিকতার প্রতি মনোযোগী",
                "ইতিহাস ও প্রেক্ষাপট", null
            ),
            CharacterProfile(
                "technologist", "speaker.technologist", "voice.bn-BD.technologist",
                "প্রযুক্তিগত, architecture ও implementation-কেন্দ্রিক",
                "প্রযুক্তি ও engineering", null
            ),
            CharacterProfile(
                "strategist", "speaker.strategist", "voice.bn-BD.strategist",
                "দীর্ঘমেয়াদি পরিকল্পনা, trade-off ও measurable outcomes-কেন্দ্রিক",
                "কৌশল ও অগ্রাধিকার", null
            ),
            CharacterProfile(
                "skeptic", "speaker.skeptic", "voice.bn-BD.skeptic",
                "দাবি যাচাই করে, দুর্বল অনুমান ও counterexample খোঁজে",
                "সমালোচনামূলক পরীক্ষা", null
            ),
            CharacterProfile(
                "creator", "speaker.creator", "voice.bn-BD.creator",
                "সৃজনশীল, narrative ও audience experience-কেন্দ্রিক",
                "সৃজনশীল ধারণা ও storytelling", null
            ),
            CharacterProfile(
                "economist", "speaker.economist", "voice.bn-BD.economist",
                "খরচ, incentive, efficiency ও resource allocation-কেন্দ্রিক",
                "অর্থনীতি ও resource analysis", null
            ),
            CharacterProfile(
                "ethicist", "speaker.ethicist", "voice.bn-BD.ethicist",
                "নৈতিকতা, fairness, privacy ও সামাজিক প্রভাব বিশ্লেষণ করে",
                "নৈতিকতা ও মানবিক প্রভাব", null
            ),
            CharacterProfile(
                "futurist", "speaker.futurist", "voice.bn-BD.futurist",
                "ভবিষ্যৎ সম্ভাবনা, scenario ও দ্বিতীয়-ক্রমের প্রভাব নিয়ে চিন্তা করে",
                "ভবিষ্যৎ scenario ও ঝুঁকি", null
            ),
            CharacterProfile(
                "verifier", "speaker.verifier", "voice.bn-BD.verifier",
                "স্বতন্ত্র, প্রমাণ-নির্ভর, অস্পষ্টতা ও unresolved claim চিহ্নিত করে",
                "স্বাধীন evidence convergence review", null
            )
        )
    }
}

enum class DebateState { OPEN, PAUSED, CONVERGED, STOPPED }

data class DebateTurn(
    val index: Long,
    val round: Long,
    val characterId: String,
    val speakerId: String,
    val statement: String,
    val evidenceIds: List<String>
)

data class DebateSession(
    val id: String,
    val topic: String,
    val participantIds: List<String>,
    val turns: List<DebateTurn> = emptyList(),
    val state: DebateState = DebateState.OPEN,
    val verifierId: String? = null,
    val verifierEvidenceIds: List<String> = emptyList(),
    val verifierSummary: String? = null,
    val availableEvidenceIds: List<String> = emptyList()
)

/** Debate length is evidence-driven and intentionally has no fixed round cap. */
class DebateSessionController(
    private val characters: CharacterRegistry,
    private val evidenceExists: (String) -> Boolean = { false }
) {
    private val sessions = LinkedHashMap<String, DebateSession>()

    @Synchronized fun start(
        sessionId: String,
        topic: String,
        participantIds: List<String>,
        evidenceIds: List<String> = emptyList()
    ): DebateSession {
        require(sessionId.isNotBlank() && topic.isNotBlank())
        require(participantIds.size in 2..MAX_PARTICIPANTS) { "Debate requires 2 to 12 participants." }
        require(participantIds.distinct().size == participantIds.size) { "Duplicate participant." }
        require(participantIds.all { characters.find(it) != null }) { "Every participant must be registered." }
        require(VERIFIER_ID !in participantIds) { "The independent verifier cannot be a debate participant." }
        val verifiedEvidenceIds = validateEvidenceIds(evidenceIds)
        require(sessions[sessionId] == null) { "Debate session already exists." }
        return DebateSession(
            id = sessionId,
            topic = topic,
            participantIds = participantIds.toList(),
            availableEvidenceIds = verifiedEvidenceIds
        ).also { sessions[sessionId] = it }
    }

    @Synchronized fun appendTurn(
        sessionId: String,
        characterId: String,
        statement: String,
        evidenceIds: List<String>
    ): DebateSession {
        val current = requireSession(sessionId)
        require(current.state == DebateState.OPEN) { "Debate is not open." }
        val profile = characters.find(characterId) ?: error("Character is not registered.")
        require(characterId in current.participantIds) { "Character is not a participant." }
        require(statement.isNotBlank())
        val attachedEvidenceIds = validateEvidenceIds(evidenceIds)
        require(attachedEvidenceIds.all { it in current.availableEvidenceIds }) {
            "A Debate turn may cite only evidence attached to its session."
        }
        val index = current.turns.size.toLong() + 1L
        val round = (current.turns.size / current.participantIds.size).toLong() + 1L
        val updated = current.copy(
            turns = current.turns + DebateTurn(index, round, profile.characterId, profile.speakerId, statement, attachedEvidenceIds)
        )
        sessions[sessionId] = updated
        return updated
    }

    @Synchronized fun pause(sessionId: String): DebateSession = update(sessionId) {
        require(it.state == DebateState.OPEN)
        it.copy(state = DebateState.PAUSED)
    }

    @Synchronized fun resume(sessionId: String): DebateSession = update(sessionId) {
        require(it.state == DebateState.PAUSED)
        it.copy(state = DebateState.OPEN)
    }

    /** A verifier must be outside the participant roster and cite evidence before convergence. */
    @Synchronized fun recordVerifierResult(
        sessionId: String,
        verifierId: String,
        evidenceIds: List<String>,
        passed: Boolean
    ): DebateSession = update(sessionId) {
        require(it.state == DebateState.OPEN || it.state == DebateState.PAUSED)
        require(verifierId == VERIFIER_ID && characters.find(verifierId) != null &&
            verifierId !in it.participantIds
        ) { "Only the registered independent Verifier character may converge a Debate." }
        val verifiedEvidenceIds = validateEvidenceIds(evidenceIds)
        require(verifiedEvidenceIds.isNotEmpty()) { "Verifier evidence is required." }
        require(verifiedEvidenceIds.all { it in it.availableEvidenceIds }) {
            "The verifier may cite only evidence attached to this Debate session."
        }
        it.copy(
            state = if (passed) DebateState.CONVERGED else DebateState.OPEN,
            verifierId = verifierId,
            verifierEvidenceIds = verifiedEvidenceIds,
            verifierSummary = null
        )
    }

    @Synchronized fun stop(sessionId: String): DebateSession = update(sessionId) {
        require(it.state != DebateState.CONVERGED)
        it.copy(state = DebateState.STOPPED)
    }

    @Synchronized fun recordVerifierResult(
        sessionId: String,
        verifierId: String,
        evidenceIds: List<String>,
        passed: Boolean,
        summary: String
    ): DebateSession = update(sessionId) {
        require(summary.isNotBlank() && summary.length <= MAX_VERIFIER_SUMMARY_CHARS)
        val verified = recordVerifierResultWithoutSummary(it, verifierId, evidenceIds, passed)
        verified.copy(verifierSummary = summary.trim())
    }

    private fun recordVerifierResultWithoutSummary(
        current: DebateSession,
        verifierId: String,
        evidenceIds: List<String>,
        passed: Boolean
    ): DebateSession {
        require(current.state == DebateState.OPEN || current.state == DebateState.PAUSED)
        require(verifierId == VERIFIER_ID && characters.find(verifierId) != null &&
            verifierId !in current.participantIds
        ) { "Only the registered independent Verifier character may converge a Debate." }
        val verifiedEvidenceIds = validateEvidenceIds(evidenceIds)
        require(verifiedEvidenceIds.isNotEmpty()) { "Verifier evidence is required." }
        require(verifiedEvidenceIds.all { it in current.availableEvidenceIds }) {
            "The verifier may cite only evidence attached to this Debate session."
        }
        return current.copy(
            state = if (passed) DebateState.CONVERGED else DebateState.OPEN,
            verifierId = verifierId,
            verifierEvidenceIds = verifiedEvidenceIds
        )
    }

    @Synchronized fun get(sessionId: String): DebateSession? = sessions[sessionId]

    private fun validateEvidenceIds(ids: List<String>): List<String> {
        require(ids.size <= MAX_EVIDENCE_IDS) { "A Debate may attach at most $MAX_EVIDENCE_IDS source records." }
        require(ids.distinct().size == ids.size) { "Duplicate Debate evidence ID." }
        require(ids.all { id ->
            id.matches(EVIDENCE_ID) && runCatching { evidenceExists(id) }.getOrDefault(false)
        }) { "Every Debate evidence ID must resolve to an owner-verified source record." }
        return ids.toList()
    }

    private fun requireSession(id: String) = sessions[id] ?: error("Debate session not found.")
    private inline fun update(id: String, transform: (DebateSession) -> DebateSession): DebateSession {
        val result = transform(requireSession(id))
        sessions[id] = result
        return result
    }

    companion object {
        const val MAX_PARTICIPANTS = 12
        const val MAX_EVIDENCE_IDS = 8
        const val MAX_VERIFIER_SUMMARY_CHARS = 1_500
        const val VERIFIER_ID = "verifier"
        private val EVIDENCE_ID = Regex("^[A-Za-z0-9_-]{1,64}$")
    }
}
