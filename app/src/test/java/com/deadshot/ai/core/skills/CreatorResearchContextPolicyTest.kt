package com.deadshot.ai.core.skills

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CreatorResearchContextPolicyTest {
    @Test
    fun researchContextIsBoundedToFourThousandCharacters() {
        val source = "evidence ".repeat(1_000)
        val bounded = CreatorResearchContextPolicy.bounded(source)
        assertEquals(CreatorResearchContextPolicy.MAX_CHARS, bounded.length)
    }

    @Test
    fun researchContextRemovesControlCharactersButPreservesLineBoundaries() {
        val bounded = CreatorResearchContextPolicy.bounded(
            "Claim A: 42\u0000\u0001\nClaim B: 84\tunits"
        )
        assertTrue(bounded.contains("Claim A: 42\nClaim B: 84\tunits"))
        assertFalse(bounded.any { Character.isISOControl(it) && it != '\n' && it != '\r' && it != '\t' })
    }

    @Test
    fun emptyResearchRemainsEmptyAndCannotCreateEvidenceByItself() {
        assertEquals("", CreatorResearchContextPolicy.bounded(""))
    }
}
