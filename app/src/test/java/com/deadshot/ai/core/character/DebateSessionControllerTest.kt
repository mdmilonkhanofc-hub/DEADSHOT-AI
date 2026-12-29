package com.deadshot.ai.core.character

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class DebateSessionControllerTest {
    @Test fun debateHasTwelveParticipantCeilingButNoRoundCeiling() {
        val registry = CharacterRegistry()
        for (i in 1..10) {
            registry.register(CharacterProfile(
                "specialist.$i", "speaker.specialist.$i", "voice.profile.$i",
                "Specialist $i", "Evidence role $i", null
            ))
        }
        val controller = DebateSessionController(registry) { it == "evidence-1" }
        val participants = registry.all().map { it.characterId }.filter { it != "verifier" }.take(12)
        controller.start("debate-1", "প্রমাণভিত্তিক প্রশ্ন", participants, listOf("evidence-1"))
        repeat(40) { index ->
            val participant = participants[index % participants.size]
            controller.appendTurn("debate-1", participant, "Contribution " + index + " [EVIDENCE:evidence-1]", listOf("evidence-1"))
        }
        assertEquals(40, controller.get("debate-1")?.turns?.size)
        assertEquals(4L, controller.get("debate-1")?.turns?.last()?.round)
        assertThrows(IllegalArgumentException::class.java) {
            controller.start("debate-too-many", "topic", participants + "normal")
        }
    }

    @Test fun onlyIndependentEvidenceBackedVerifierCanConverge() {
        val controller = DebateSessionController(CharacterRegistry()) {
            it == "src-1" || it == "src-2"
        }
        controller.start("d", "topic", listOf("normal", "dark"), listOf("src-1", "src-2"))
        controller.appendTurn("d", "normal", "Claim [EVIDENCE:src-1]", listOf("src-1"))
        assertThrows(IllegalArgumentException::class.java) {
            controller.recordVerifierResult("d", "normal", listOf("src-1"), true)
        }
        assertThrows(IllegalArgumentException::class.java) {
            controller.recordVerifierResult("d", "verifier", emptyList(), true)
        }
        assertThrows(IllegalArgumentException::class.java) {
            controller.recordVerifierResult("d", "independent-verifier", listOf("src-1", "src-2"), true)
        }
        val result = controller.recordVerifierResult(
            "d", "verifier", listOf("src-1", "src-2"), true, "Host-resolved evidence review passed."
        )
        assertEquals(DebateState.CONVERGED, result.state)
    }

    @Test fun rejectsUnresolvedEvidenceAndVerifierCannotBeParticipant() {
        val controller = DebateSessionController(CharacterRegistry()) { it == "trusted-id" }
        assertThrows(IllegalArgumentException::class.java) {
            controller.start("bad", "topic", listOf("normal", "dark"), listOf("model-invented-id"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            controller.start("bad-roster", "topic", listOf("normal", "verifier"))
        }
        controller.start("good", "topic", listOf("normal", "dark"), listOf("trusted-id"))
        assertThrows(IllegalArgumentException::class.java) {
            controller.appendTurn("good", "normal", "claim", listOf("not-attached"))
        }
    }

    @Test fun turnEvidenceMustMatchVisibleCitationMarkersExactly() {
        val controller = DebateSessionController(CharacterRegistry()) { it == "trusted-id" }
        controller.start("d", "topic", listOf("normal", "dark"), listOf("trusted-id"))
        assertThrows(IllegalArgumentException::class.java) {
            controller.appendTurn("d", "normal", "An uncited claim", listOf("trusted-id"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            controller.appendTurn(
                "d", "normal",
                "Duplicate [EVIDENCE:trusted-id] [EVIDENCE:trusted-id]",
                listOf("trusted-id", "trusted-id")
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            controller.appendTurn(
                "d", "normal",
                "Cites an unattached [EVIDENCE:other-id]",
                listOf("other-id")
            )
        }
    }

    @Test fun onlyRegisteredProfilesCanBeUsed() {
        val controller = DebateSessionController(CharacterRegistry())
        assertThrows(IllegalArgumentException::class.java) {
            controller.start("d", "topic", listOf("normal", "made-up"))
        }
    }
}
