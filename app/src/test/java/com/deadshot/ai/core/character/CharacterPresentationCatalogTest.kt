package com.deadshot.ai.core.character

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CharacterPresentationCatalogTest {
    @Test fun everyBuiltInCharacterHasPresentationMetadata() {
        val registeredIds = CharacterRegistry().all().map { it.characterId }.toSet()
        val presentationIds = CharacterPresentationCatalog.all().map { it.characterId }.toSet()
        assertEquals(registeredIds, presentationIds)
    }

    @Test fun normalAndDarkHaveDistinctAccessibleIdentity() {
        val normal = CharacterPresentationCatalog.forId("normal")
        val dark = CharacterPresentationCatalog.forId("dark")
        assertNotEquals(normal.accentArgb, dark.accentArgb)
        assertNotEquals(normal.displayNameBn, dark.displayNameBn)
        assertTrue(normal.roleBn.isNotBlank())
        assertTrue(dark.roleBn.isNotBlank())
        assertTrue(normal.monogram.isNotBlank())
        assertTrue(dark.monogram.isNotBlank())
    }

    @Test fun builtInCharacterSpeakerAndVoiceProfileIdsAreStableAndUnique() {
        val profiles = CharacterRegistry().all()
        assertEquals(profiles.size, profiles.map { it.speakerId }.distinct().size)
        assertEquals(profiles.size, profiles.map { it.voiceProfileId }.distinct().size)
        assertEquals("speaker.normal", requireNotNull(profiles.firstOrNull { it.characterId == "normal" }).speakerId)
        assertEquals("speaker.dark", requireNotNull(profiles.firstOrNull { it.characterId == "dark" }).speakerId)
    }

    @Test fun customRegisteredCharactersReceiveSafeFallbackPresentation() {
        val custom = CharacterPresentationCatalog.forId("specialist.audit")
        assertEquals("বিশেষজ্ঞ", custom.displayNameBn)
        assertEquals("specialist.audit", custom.displayNameEn)
        assertTrue(custom.roleBn.isNotBlank())
        assertTrue(custom.monogram.isNotBlank())
    }
}
