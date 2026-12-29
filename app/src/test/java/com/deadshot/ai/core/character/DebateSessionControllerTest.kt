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
        val controller = DebateSessionController(registry)
        val participants = registry.all().map { it.characterId }
        controller.start("debate-1", "প্রমাণভিত্তিক প্রশ্ন", participants)
        repeat(40) { index ->
            val participant = participants[index % participants.size]
            controller.appendTurn("debate-1", participant, "Contribution " + index, listOf("evidence-" + index))
        }
        assertEquals(40, controller.get("debate-1")?.turns?.size)
        assertEquals(4L, controller.get("debate-1")?.turns?.last()?.round)
        assertThrows(IllegalArgumentException::class.java) {
            controller.start("debate-too-many", "topic", participants + "normal")
        }
    }

    @Test fun onlyIndependentEvidenceBackedVerifierCanConverge() {
        val controller = DebateSessionController(CharacterRegistry())
        controller.start("d", "topic", listOf("normal", "dark"))
        controller.appendTurn("d", "normal", "Claim", listOf("src-1"))
        assertThrows(IllegalArgumentException::class.java) {
            controller.recordVerifierResult("d", "normal", listOf("src-1"), true)
        }
        assertThrows(IllegalArgumentException::class.java) {
            controller.recordVerifierResult("d", "verifier", emptyList(), true)
        }
        val result = controller.recordVerifierResult("d", "independent-verifier", listOf("src-1", "src-2"), true)
        assertEquals(DebateState.CONVERGED, result.state)
    }

    @Test fun onlyRegisteredProfilesCanBeUsed() {
        val controller = DebateSessionController(CharacterRegistry())
        assertThrows(IllegalArgumentException::class.java) {
            controller.start("d", "topic", listOf("normal", "made-up"))
        }
    }
}
