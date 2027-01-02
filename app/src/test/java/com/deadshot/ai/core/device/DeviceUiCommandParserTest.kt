package com.deadshot.ai.core.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    @Test fun parsesExplicitDialerCommandWithoutPlacingCall() {
        val action = DeviceUiCommandParser.parse("Deadshot dial number +880 1712-345678")
        assertEquals(DeviceUiActionType.DIAL_NUMBER, action?.type)
        assertEquals("+8801712345678", action?.target)
    }

    @Test fun parsesBengaliDialerCommand() {
        val action = DeviceUiCommandParser.parse("ডেডশট ডায়ালার খোলো +8801712345678")
        assertEquals(DeviceUiActionType.DIAL_NUMBER, action?.type)
        assertEquals("+8801712345678", action?.target)
    }

    @Test fun parsesSmsComposerCommandAndPreservesMessageCase() {
        val action = DeviceUiCommandParser.parse(
            "DEADSHOT compose SMS to +8801712345678 message: Hello Monir, Your OTP is not included."
        )
        assertEquals(DeviceUiActionType.COMPOSE_SMS, action?.type)
        assertEquals("+8801712345678", action?.target)
        assertEquals("Hello Monir, Your OTP is not included.", action?.value)
    }

    @Test fun rejectsUnprefixedOrOverlongCommunicationCommands() {
        assertNull(DeviceUiCommandParser.parse("Dial +8801712345678"))
        assertNull(DeviceUiCommandParser.parse("Send SMS to +8801712345678: hello"))
        assertNull(
            DeviceUiCommandParser.parse(
                "deadshot compose sms to +8801712345678 message: " + "x".repeat(501)
            )
        )
    }

    @Test fun sensitiveTapActionsRequireExplicitOwnerApproval() {
        listOf("Publish", "Send", "Delete", "Pay now", "Transfer").forEach { label ->
            assertTrue(
                "Sensitive tap target must require approval: " + label,
                DeviceUiActionRiskPolicy.requiresOwnerApproval("deadshot tap text: " + label)
            )
        }
        assertFalse(DeviceUiActionRiskPolicy.requiresOwnerApproval("deadshot tap text: Settings"))
        assertFalse(DeviceUiActionRiskPolicy.requiresOwnerApproval("deadshot open app YouTube"))
        assertFalse(DeviceUiActionRiskPolicy.requiresOwnerApproval("deadshot scroll down"))
    }

    @Test fun sensitiveTextEntryRequiresExplicitOwnerApproval() {
        assertTrue(
            DeviceUiActionRiskPolicy.requiresOwnerApproval(
                "deadshot type text: publish the video into field: Description"
            )
        )
        assertTrue(
            DeviceUiActionRiskPolicy.requiresOwnerApproval(
                "deadshot type text: pay now into field: Search"
            )
        )
        assertFalse(
            DeviceUiActionRiskPolicy.requiresOwnerApproval(
                "deadshot type text: Android updates into field: Search"
            )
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
