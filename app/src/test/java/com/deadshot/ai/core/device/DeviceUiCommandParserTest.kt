package com.deadshot.ai.core.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeviceUiCommandParserTest {
    @Test fun parsesExactOwnerRequestedAppLaunch() {
        val action = DeviceUiCommandParser.parse("Deadshot open app YouTube")
        assertEquals(DeviceUiActionType.OPEN_APP, action?.type)
        assertEquals("youtube", action?.target)
    }

    @Test fun parsesExactTextTapWithoutCoordinatesOrScripts() {
        val action = DeviceUiCommandParser.parse("ডেডশট tap text: Settings")
        assertEquals(DeviceUiActionType.TAP_EXACT_TEXT, action?.type)
        assertEquals("settings", action?.target)
    }

    @Test fun parsesBoundedTextEntryIntoNamedField() {
        val action = DeviceUiCommandParser.parse(
            "deadshot type text: Search for Android updates into field: Search"
        )
        assertEquals(DeviceUiActionType.TYPE_IN_FIELD, action?.type)
        assertEquals("search", action?.target)
        assertEquals("search for android updates", action?.value)
    }

    @Test fun parsesScrollDirections() {
        assertEquals(
            DeviceUiActionType.SCROLL_DOWN,
            DeviceUiCommandParser.parse("deadshot scroll down")?.type
        )
        assertEquals(
            DeviceUiActionType.SCROLL_UP,
            DeviceUiCommandParser.parse("ডেডশট উপরে স্ক্রল")?.type
        )
    }

    @Test fun rejectsUnprefixedCommandsAndArbitraryCoordinates() {
        assertNull(DeviceUiCommandParser.parse("Tap Pay now"))
        assertNull(DeviceUiCommandParser.parse("deadshot tap at 400,900"))
        assertNull(DeviceUiCommandParser.parse("deadshot run adb shell input tap 1 2"))
        assertNull(DeviceUiCommandParser.parse("open YouTube"))
    }

    @Test fun rejectsUnboundedOrEmptyTargets() {
        assertNull(DeviceUiCommandParser.parse("deadshot tap text: "))
        assertNull(DeviceUiCommandParser.parse("deadshot open app " + "x".repeat(101)))
    }
}
