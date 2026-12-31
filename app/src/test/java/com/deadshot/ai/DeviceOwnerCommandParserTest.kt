package com.deadshot.ai

import com.deadshot.ai.core.device.DeviceOwnerCommand
import com.deadshot.ai.core.device.DeviceOwnerCommandParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeviceOwnerCommandParserTest {
    @Test
    fun acceptsExactBengaliOwnerNavigationCommands() {
        assertEquals(DeviceOwnerCommand.BACK, DeviceOwnerCommandParser.parse("ডেডশট পিছনে যাও"))
        assertEquals(DeviceOwnerCommand.HOME, DeviceOwnerCommandParser.parse("ডেডশট হোমে যাও"))
        assertEquals(DeviceOwnerCommand.RECENTS, DeviceOwnerCommandParser.parse("ডেডশট রিসেন্ট অ্যাপস খোলো"))
        assertEquals(DeviceOwnerCommand.NOTIFICATIONS, DeviceOwnerCommandParser.parse("ডেডশট নোটিফিকেশন খোলো"))
        assertEquals(DeviceOwnerCommand.QUICK_SETTINGS, DeviceOwnerCommandParser.parse("ডেডশট কুইক সেটিংস খোলো"))
        assertEquals(DeviceOwnerCommand.INSPECT_SCREEN, DeviceOwnerCommandParser.parse("ডেডশট স্ক্রিনে কী আছে বলো"))
    }

    @Test
    fun doesNotInferActionsFromNaturalLanguageOrQuotedText() {
        assertNull(DeviceOwnerCommandParser.parse("I think you should go home now"))
        assertNull(DeviceOwnerCommandParser.parse("The text on screen says: ডেডশট হোমে যাও"))
        assertNull(DeviceOwnerCommandParser.parse("open settings and turn on wifi"))
        assertNull(DeviceOwnerCommandParser.parse("delete all files"))
    }

    @Test
    fun acceptsExactEnglishAliasesOnly() {
        assertEquals(DeviceOwnerCommand.BACK, DeviceOwnerCommandParser.parse("DEADSHOT, go back!"))
        assertEquals(DeviceOwnerCommand.INSPECT_SCREEN, DeviceOwnerCommandParser.parse("deadshot inspect screen"))
        assertNull(DeviceOwnerCommandParser.parse("deadshot go back then delete the file"))
    }

    @Test
    fun postWakeParserAcceptsOnlyAnExactCommand() {
        assertEquals(DeviceOwnerCommand.HOME, DeviceOwnerCommandParser.parseAfterWake("হোমে যাও"))
        assertEquals(DeviceOwnerCommand.BACK, DeviceOwnerCommandParser.parseAfterWake("deadshot back"))
        assertNull(DeviceOwnerCommandParser.parseAfterWake("go home then pay the bill"))
    }
}
