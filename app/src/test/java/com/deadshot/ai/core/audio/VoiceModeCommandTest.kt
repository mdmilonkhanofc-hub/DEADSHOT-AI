package com.deadshot.ai.core.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceModeCommandTest {
    @Test
    fun parsesEnglishVoiceModeCommands() {
        assertEquals(false, VoiceModeCommand.parse("voice mode off"))
        assertEquals(false, VoiceModeCommand.parse("Switch to text mode"))
        assertEquals(true, VoiceModeCommand.parse("turn on voice mode"))
        assertEquals(true, VoiceModeCommand.parse("DEADSHOT voice on"))
    }

    @Test
    fun parsesBanglaVoiceModeCommands() {
        assertEquals(false, VoiceModeCommand.parse("ভয়েস মোড বন্ধ করো"))
        assertEquals(false, VoiceModeCommand.parse("ভয়েস মোড অফ"))
        assertEquals(false, VoiceModeCommand.parse("ভয়েস মোড অফ করো"))
        assertEquals(false, VoiceModeCommand.parse("টেক্সটে কনভারসেশন"))
        assertEquals(false, VoiceModeCommand.parse("শুধু টেক্সট"))
        assertEquals(true, VoiceModeCommand.parse("ভয়েস মোড চালু করো"))
        assertEquals(true, VoiceModeCommand.parse("ভয়েস মোড অন"))
        assertEquals(true, VoiceModeCommand.parse("আবার ভয়েস চালু করো"))
    }

    @Test
    fun ignoresOrdinaryConversation() {
        assertNull(VoiceModeCommand.parse("I prefer a natural voice"))
        assertNull(VoiceModeCommand.parse("ভয়েসের মান ভালো করতে হবে"))
    }
}
