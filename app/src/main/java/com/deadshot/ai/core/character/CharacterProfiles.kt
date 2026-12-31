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
            require(profiles.values.count { it.voiceProfileId == profile.voiceProfileId } == 1) {
                "Voice profile IDs must be unique."
            }
        }
    }

    @Synchronized fun register(profile: CharacterProfile) {
        require(profiles[profile.characterId] == null) { "Character already registered." }
        require(profiles.values.none { it.speakerId == profile.speakerId }) { "Speaker ID already registered." }
        require(profiles.values.none { it.voiceProfileId == profile.voiceProfileId }) { "Voice profile ID already registered." }
        profiles[profile.characterId] = profile
    }

    @Synchronized
    fun unregisterDynamic(characterId: String) {
        require(characterId.startsWith("dynamic.")) {
            "Only dynamic Character profiles can be removed by the agent lifecycle."
        }
        profiles.remove(characterId)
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
            ),
            CharacterProfile(
                "normal_n1", "speaker.normal.n1", "voice.bn-BD.normal.n1",
                "Normal N1 Intelligence & Operations: warm, methodical, evidence-first and patient. Explains sources, facts, assumptions and plans in a structured, collaborative style.",
                "N1 · Intelligence & Operations — research, evidence mapping, fact checking, strategy, planning and cross-agent coordination",
                null
            ),
            CharacterProfile(
                "normal_n2", "speaker.normal.n2", "voice.bn-BD.normal.n2",
                "Normal N2 Engineering & Production: practical, technically fluent, implementation-first and calmly problem-solving. Uses precise terminology, concrete steps and reproducible diagnostics.",
                "N2 · Engineering & Production — coding support, debugging, technical design, scripts, visual production, timeline, audio and video",
                null
            ),
            CharacterProfile(
                "normal_n3", "speaker.normal.n3", "voice.bn-BD.normal.n3",
                "Normal N3 Communications & Publishing: articulate, audience-aware, naturally expressive and constructive. Prioritizes clarity, ethical persuasion, publishing quality and concise explanations.",
                "N3 · Communications & Publishing — communication strategy, publishing, YouTube, metadata, thumbnails, rights and audience operations",
                null
            ),
            CharacterProfile(
                "dark_d1", "speaker.dark.d1", "voice.bn-BD.dark.d1",
                "Dark D1 Cyber Intelligence: tactical, indicator-focused, highly cautious about attribution and explicit about evidence confidence. Delivers concise intelligence briefs.",
                "D1 · Cyber Intelligence — defensive indicator extraction, advisory triage and evidence-led threat context",
                null
            ),
            CharacterProfile(
                "dark_d2", "speaker.dark.d2", "voice.bn-BD.dark.d2",
                "Dark D2 Security Engineering: technically exact, rigorous, skeptical and remediation-driven. Reports reproducible findings, affected lines, severity limits and engineering fixes.",
                "D2 · Security Engineering — static code/config review and the 19-module offline defensive analyzer framework",
                null
            ),
            CharacterProfile(
                "dark_d3", "speaker.dark.d3", "voice.bn-BD.dark.d3",
                "Dark D3 Forensics & Defense: methodical, composed and chronological. Prioritizes evidence integrity, chain of custody, incident timelines and defensive recovery.",
                "D3 · Forensics & Defense — supplied-log triage, incident evidence, timeline analysis and response recommendations",
                null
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
    val availableEvidenceIds: List<String> = emptyList(),
    val createdAtEpochMillis: Long = System.currentTimeMillis(),
    val updatedAtEpochMillis: Long = createdAtEpochMillis
)

/** Debate length is evidence-driven and intentionally has no fixed round cap. */
class DebateSessionController(
    private val characters: CharacterRegistry,
    private val evidenceExists: (String) -> Boolean = { false },
    private val persistence: DebateSessionPersistence? = null
) {
    private val sessions = LinkedHashMap<String, DebateSession>()
    private var persistenceFailure: String? = null

    val recoveryError: String?
        @Synchronized get() = persistenceFailure

    init {
        try {
            val restored = persistence?.loadAll().orEmpty()
            require(restored.map { it.id }.distinct().size == restored.size) {
                "Persisted Debate session IDs are duplicated."
            }
            restored.forEach { session ->
                validateRestoredSession(session)
                sessions[session.id] = session
            }
        } catch (failure: Exception) {
            sessions.clear()
            persistenceFailure = failure.message ?: failure.javaClass.simpleName
        }
    }

    @Synchronized fun start(
        sessionId: String,
        topic: String,
        participantIds: List<String>,
        evidenceIds: List<String> = emptyList()
    ): DebateSession {
        require(sessionId.isNotBlank() && sessionId.length <= 80)
        require(topic.isNotBlank() && topic.length <= MAX_TOPIC_CHARS)
        require(participantIds.size in 2..MAX_PARTICIPANTS) { "Debate requires 2 to 12 participants." }
        require(participantIds.distinct().size == participantIds.size) { "Duplicate participant." }
        require(participantIds.all { characters.find(it) != null }) { "Every participant must be registered." }
        require(VERIFIER_ID !in participantIds) { "The independent verifier cannot be a debate participant." }
        val verifiedEvidenceIds = validateEvidenceIds(evidenceIds)
        require(sessions[sessionId] == null) { "Debate session already exists." }
        require(sessions.values.none { it.state == DebateState.OPEN || it.state == DebateState.PAUSED }) {
            "An existing Debate session is still active. Resume or stop it before starting another session."
        }
        check(persistenceFailure == null) {
            "Debate session persistence is unavailable; the previous session cannot be safely restored: " + persistenceFailure.orEmpty()
        }
        val session = DebateSession(
            id = sessionId,
            topic = topic,
            participantIds = participantIds.toList(),
            availableEvidenceIds = verifiedEvidenceIds
        )
        commit(session)
        return session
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
        require(statement.isNotBlank() && statement.length <= MAX_TURN_CHARS) {
            "A Debate turn must contain 1–$MAX_TURN_CHARS characters."
        }
        val attachedEvidenceIds = validateEvidenceIdSyntax(evidenceIds)
        val visibleCitations = EVIDENCE_MARKER.findAll(statement).map { it.groupValues[1] }.toList()
        require(visibleCitations.distinct().size == visibleCitations.size &&
            visibleCitations == attachedEvidenceIds
        ) { "A Debate turn's stored evidence IDs must exactly match its visible host-validated citation markers." }
        require(attachedEvidenceIds.all { it in current.availableEvidenceIds }) {
            "A Debate turn may cite only evidence attached to its session."
        }
        val index = current.turns.size.toLong() + 1L
        val round = (current.turns.size / current.participantIds.size).toLong() + 1L
        val updated = current.copy(
            turns = current.turns + DebateTurn(index, round, profile.characterId, profile.speakerId, statement, attachedEvidenceIds),
            updatedAtEpochMillis = maxOf(current.createdAtEpochMillis, System.currentTimeMillis())
        )
        commit(updated)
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

    /** Explicitly ends an open or paused session and persists its terminal state. */
    @Synchronized fun stop(sessionId: String): DebateSession = update(sessionId) {
        require(it.state == DebateState.OPEN || it.state == DebateState.PAUSED) {
            "Only an open or paused Debate can be stopped."
        }
        it.copy(state = DebateState.STOPPED)
    }

    /** Only the registered independent Verifier can evaluate host-verified session evidence. */
    @Synchronized internal fun recordVerifierResult(
        sessionId: String,
        verifierId: String,
        evidenceIds: List<String>,
        passed: Boolean,
        summary: String? = null
    ): DebateSession = update(sessionId) { current ->
        require(current.state == DebateState.OPEN || current.state == DebateState.PAUSED)
        require(verifierId == VERIFIER_ID && characters.find(verifierId) != null &&
            verifierId !in current.participantIds
        ) { "Only the registered independent Verifier character may converge a Debate." }
        val verifiedEvidenceIds = validateEvidenceIds(evidenceIds)
        require(verifiedEvidenceIds.isNotEmpty()) { "Verifier evidence is required." }
        val citedInTranscript = current.turns.flatMap { it.evidenceIds }.toSet()
        require(verifiedEvidenceIds.all { evidenceId -> evidenceId in citedInTranscript }) {
            "The verifier may cite only evidence actually cited by a Debate turn."
        }
        val normalizedSummary = summary?.trim()
        require(summary == null || !normalizedSummary.isNullOrBlank() &&
            normalizedSummary.length <= MAX_VERIFIER_SUMMARY_CHARS
        ) { "Verifier summary is empty or too large." }
        require(!passed || !normalizedSummary.isNullOrBlank()) {
            "A converged Debate requires the independent verifier's written assessment."
        }
        current.copy(
            state = if (passed) DebateState.CONVERGED else current.state,
            verifierId = verifierId,
            verifierEvidenceIds = verifiedEvidenceIds,
            verifierSummary = normalizedSummary
        )
    }

    @Synchronized fun get(sessionId: String): DebateSession? = sessions[sessionId]

    @Synchronized fun latestResumableSession(): DebateSession? =
        sessions.values
            .filter { it.state == DebateState.OPEN || it.state == DebateState.PAUSED }
            .maxByOrNull { it.updatedAtEpochMillis }

    private fun validateRestoredSession(session: DebateSession) {
        require(session.id.matches(PERSISTED_SESSION_ID)) { "Persisted Debate session ID is invalid." }
        require(session.topic.isNotBlank() && session.topic.length <= MAX_TOPIC_CHARS) {
            "Persisted Debate topic is invalid."
        }
        require(session.participantIds.size in 2..MAX_PARTICIPANTS &&
            session.participantIds.distinct().size == session.participantIds.size &&
            session.participantIds.none { it == VERIFIER_ID } &&
            session.participantIds.all { characters.find(it) != null }
        ) { "Persisted Debate participant roster is invalid." }
        require(session.createdAtEpochMillis > 0L &&
            session.updatedAtEpochMillis >= session.createdAtEpochMillis
        ) { "Persisted Debate timestamps are invalid." }
        val available = validateEvidenceIds(session.availableEvidenceIds).toSet()
        session.turns.forEachIndexed { index, turn ->
            val profile = characters.find(turn.characterId)
            require(profile != null && turn.characterId in session.participantIds &&
                turn.speakerId == profile.speakerId &&
                turn.index == index.toLong() + 1L &&
                turn.round == (index / session.participantIds.size).toLong() + 1L &&
                turn.statement.isNotBlank() && turn.statement.length <= MAX_TURN_CHARS
            ) { "Persisted Debate transcript attribution or ordering is invalid." }
            val citations = validateEvidenceIdSyntax(turn.evidenceIds)
            val visibleCitations = EVIDENCE_MARKER.findAll(turn.statement).map { it.groupValues[1] }.toList()
            require(visibleCitations.distinct().size == visibleCitations.size &&
                visibleCitations == citations
            ) { "Persisted Debate turn citations do not match its transcript text." }
            require(citations.all { it in available }) {
                "Persisted Debate turn cites evidence outside its session."
            }
        }
        if (session.verifierId != null) {
            require(session.verifierId == VERIFIER_ID && characters.find(VERIFIER_ID) != null &&
                VERIFIER_ID !in session.participantIds
            ) { "Persisted Debate verifier identity is invalid." }
            val verifierEvidence = validateEvidenceIdSyntax(session.verifierEvidenceIds)
            val citedInTranscript = session.turns.flatMap { it.evidenceIds }.toSet()
            require(verifierEvidence.isNotEmpty() &&
                verifierEvidence.all { it in available && it in citedInTranscript }
            ) {
                "Persisted Debate verifier evidence was not cited by the transcript."
            }
        } else {
            require(session.verifierEvidenceIds.isEmpty()) {
                "Persisted Debate verifier evidence has no registered verifier."
            }
        }
        if (session.state == DebateState.CONVERGED) {
            require(session.verifierId == VERIFIER_ID &&
                session.verifierSummary?.isNotBlank() == true &&
                session.verifierEvidenceIds.isNotEmpty()
            ) { "Persisted converged Debate lacks an independent verifier record." }
        }
    }

    private fun commit(session: DebateSession) {
        check(persistenceFailure == null) {
            "Debate session persistence is unavailable: " + persistenceFailure.orEmpty()
        }
        val previous = sessions[session.id]
        sessions[session.id] = session
        try {
            persistence?.saveAll(sessions.values.toList())
        } catch (failure: Exception) {
            if (previous == null) sessions.remove(session.id) else sessions[session.id] = previous
            persistenceFailure = failure.message ?: failure.javaClass.simpleName
            throw failure
        }
    }

    private fun validateEvidenceIdSyntax(ids: List<String>): List<String> {
        require(ids.size <= MAX_EVIDENCE_IDS) {
            "A Debate may attach at most $MAX_EVIDENCE_IDS source records."
        }
        require(ids.distinct().size == ids.size) { "Duplicate Debate evidence ID." }
        require(ids.all { it.matches(EVIDENCE_ID) }) { "A Debate evidence ID is malformed." }
        return ids.toList()
    }

    private fun validateEvidenceIds(ids: List<String>): List<String> {
        val normalized = validateEvidenceIdSyntax(ids)
        require(normalized.all { id -> runCatching { evidenceExists(id) }.getOrDefault(false) }) {
            "Every Debate evidence ID must resolve to an owner-verified source record."
        }
        return normalized
    }

    private fun requireSession(id: String) = sessions[id] ?: error("Debate session not found.")
    private inline fun update(id: String, transform: (DebateSession) -> DebateSession): DebateSession {
        val current = requireSession(id)
        val result = transform(current).copy(updatedAtEpochMillis = maxOf(current.createdAtEpochMillis, System.currentTimeMillis()))
        commit(result)
        return result
    }

    companion object {
        const val MAX_PARTICIPANTS = 12
        const val MAX_EVIDENCE_IDS = 8
        const val MAX_VERIFIER_SUMMARY_CHARS = 1_500
        const val MAX_TOPIC_CHARS = 500
        const val MAX_TURN_CHARS = 3_000
        const val VERIFIER_ID = "verifier"
        private val EVIDENCE_ID = Regex("^[A-Za-z0-9_-]{1,64}$")
        private val EVIDENCE_MARKER = Regex("\\[EVIDENCE:([A-Za-z0-9_-]{1,64})\\]")
        private val PERSISTED_SESSION_ID = Regex("^debate-[A-Fa-f0-9-]{36}$")
    }
}
