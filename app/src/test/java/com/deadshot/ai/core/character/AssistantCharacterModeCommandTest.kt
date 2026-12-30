package com.deadshot.ai.core.character

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantCharacterModeCommandTest {
    @Test fun recognizesExplicitEnglishAndBengaliDarkCommands() {
        assertEquals(AssistantCharacterMode.DARK, AssistantCharacterModeCommand.parse("switch to Dark mode"))
        assertEquals(AssistantCharacterMode.DARK, AssistantCharacterModeCommand.parse("ডার্ক মোড চালু করো"))
        assertEquals(AssistantCharacterMode.DARK, AssistantCharacterModeCommand.parse("ডেডশট ডার্ক হও।"))
    }

    @Test fun recognizesExplicitNormalCommandsAndDarkOff() {
        assertEquals(AssistantCharacterMode.NORMAL, AssistantCharacterModeCommand.parse("switch to normal mode"))
        assertEquals(AssistantCharacterMode.NORMAL, AssistantCharacterModeCommand.parse("স্বাভাবিক মোড"))
        assertEquals(AssistantCharacterMode.NORMAL, AssistantCharacterModeCommand.parse("ডার্ক মোড বন্ধ করো"))
    }

    @Test fun ordinaryMentionsDoNotSilentlyChangeTheConversationMode() {
        assertNull(AssistantCharacterModeCommand.parse("I prefer a dark theme for the screen."))
        assertNull(AssistantCharacterModeCommand.parse("ডার্ক চরিত্রের কাজ ব্যাখ্যা করো"))
        assertNull(AssistantCharacterModeCommand.parse("normal mode is one possible approach"))
    }

    @Test fun bothPersonasExplicitlyRetainTheSameAuthorityAndSecurityPolicy() {
        assertTrue(AssistantCharacterMode.NORMAL.personaDirective.contains("no additional tools"))
        assertTrue(AssistantCharacterMode.DARK.personaDirective.contains("no additional tools"))
        assertTrue(AssistantCharacterMode.NORMAL.personaDirective.contains("same privacy"))
        assertTrue(AssistantCharacterMode.DARK.personaDirective.contains("same privacy"))
    }
}
