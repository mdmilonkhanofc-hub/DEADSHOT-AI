package com.deadshot.ai.core.character

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class DebateSessionPersistenceTest {
    private class MemoryPersistence : DebateSessionPersistence {
        private var records: List<DebateSession> = emptyList()
        override fun loadAll(): List<DebateSession> = records.toList()
        override fun saveAll(sessions: List<DebateSession>) {
            records = sessions.toList()
        }
    }

    @Test fun openAndPausedDebateIsRestoredWithTranscriptAndSpeakerAttribution() {
        val persistence = MemoryPersistence()
        val registry = CharacterRegistry()
        val evidenceExists: (String) -> Boolean = { it == "verified-claim" }
        val first = DebateSessionController(registry, evidenceExists, persistence)
        val id = "debate-123e4567-e89b-12d3-a456-426614174000"
        first.start(id, "A reviewed topic", listOf("normal", "dark"), listOf("verified-claim"))
        first.appendTurn(
            id, "normal",
            "Supported statement [EVIDENCE:verified-claim]",
            listOf("verified-claim")
        )
        first.pause(id)

        val restored = DebateSessionController(registry, evidenceExists, persistence)
        val session = restored.latestResumableSession()
        assertNotNull(session)
        assertEquals(DebateState.PAUSED, session!!.state)
        assertEquals(id, session.id)
        assertEquals(1, session.turns.size)
        assertEquals("speaker.normal", session.turns.single().speakerId)
        assertEquals(listOf("verified-claim"), session.turns.single().evidenceIds)
        assertEquals(listOf("verified-claim"), session.availableEvidenceIds)
        assertEquals(DebateState.OPEN, restored.resume(id).state)
    }

    @Test fun invalidRestoredSpeakerOrExpiredEvidenceFailsClosed() {
        val registry = CharacterRegistry()
        val id = "debate-123e4567-e89b-12d3-a456-426614174001"
        val original = DebateSession(
            id = id,
            topic = "Topic",
            participantIds = listOf("normal", "dark"),
            turns = listOf(
                DebateTurn(1, 1, "normal", "speaker.dark", "Forged attribution", emptyList())
            )
        )
        val persistence = object : DebateSessionPersistence {
            override fun loadAll(): List<DebateSession> = listOf(original)
            override fun saveAll(sessions: List<DebateSession>) = Unit
        }
        val restored = DebateSessionController(registry, persistence = persistence)
        assertNull(restored.latestResumableSession())
        assertNotNull(restored.recoveryError)
        assertThrows(IllegalStateException::class.java) {
            restored.start("debate-123e4567-e89b-12d3-a456-426614174002", "new topic", listOf("normal", "dark"))
        }
    }

    @Test fun newSessionCannotReplaceAnUnresolvedOpenSession() {
        val controller = DebateSessionController(CharacterRegistry())
        controller.start(
            "debate-123e4567-e89b-12d3-a456-426614174003",
            "Open topic",
            listOf("normal", "dark")
        )
        assertThrows(IllegalArgumentException::class.java) {
            controller.start(
                "debate-123e4567-e89b-12d3-a456-426614174004",
                "Another topic",
                listOf("normal", "dark")
            )
        }
    }
}
