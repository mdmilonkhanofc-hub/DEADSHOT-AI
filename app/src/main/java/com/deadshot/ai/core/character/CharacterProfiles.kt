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
                characterId = "normal",
                speakerId = "speaker.normal",
                voiceProfileId = "voice.bn-BD.normal",
                personaStyle = "সহযোগী, স্বাভাবিক, সংক্ষিপ্ত ও স্পষ্ট",
                evidenceRole = "প্রধান সহায়ক ও synthesis",
                avatarAssetId = null
            ),
            CharacterProfile(
                characterId = "dark",
                speakerId = "speaker.dark",
                voiceProfileId = "voice.bn-BD.dark",
                personaStyle = "সমালোচনামূলক, সতর্ক, সরাসরি ও counterargument-কেন্দ্রিক",
                evidenceRole = "সমালোচক ও counterargument",
                avatarAssetId = null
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
    val verifierEvidenceIds: List<String> = emptyList()
)

/** Debate length is evidence-driven and intentionally has no fixed round cap. */
class DebateSessionController(private val characters: CharacterRegistry) {
    private val sessions = LinkedHashMap<String, DebateSession>()

    @Synchronized fun start(sessionId: String, topic: String, participantIds: List<String>): DebateSession {
        require(sessionId.isNotBlank() && topic.isNotBlank())
        require(participantIds.size in 2..MAX_PARTICIPANTS) { "Debate requires 2 to 12 participants." }
        require(participantIds.distinct().size == participantIds.size) { "Duplicate participant." }
        require(participantIds.all { characters.find(it) != null }) { "Every participant must be registered." }
        require(sessions[sessionId] == null) { "Debate session already exists." }
        return DebateSession(sessionId, topic, participantIds.toList()).also { sessions[sessionId] = it }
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
        val index = current.turns.size.toLong() + 1L
        val round = (current.turns.size / current.participantIds.size).toLong() + 1L
        val updated = current.copy(
            turns = current.turns + DebateTurn(index, round, profile.characterId, profile.speakerId, statement, evidenceIds.distinct())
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
        require(verifierId.isNotBlank() && verifierId !in it.participantIds) {
            "Convergence verifier must be independent of debate participants."
        }
        require(evidenceIds.isNotEmpty()) { "Verifier evidence is required." }
        it.copy(
            state = if (passed) DebateState.CONVERGED else DebateState.OPEN,
            verifierId = verifierId,
            verifierEvidenceIds = evidenceIds.distinct()
        )
    }

    @Synchronized fun stop(sessionId: String): DebateSession = update(sessionId) {
        require(it.state != DebateState.CONVERGED)
        it.copy(state = DebateState.STOPPED)
    }

    @Synchronized fun get(sessionId: String): DebateSession? = sessions[sessionId]

    private fun requireSession(id: String) = sessions[id] ?: error("Debate session not found.")
    private inline fun update(id: String, transform: (DebateSession) -> DebateSession): DebateSession {
        val result = transform(requireSession(id))
        sessions[id] = result
        return result
    }

    companion object { const val MAX_PARTICIPANTS = 12 }
}
