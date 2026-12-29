package com.deadshot.ai.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalCommandParserTest {
    private val parser = LocalCommandParser()

    @Test
    fun parsesBanglaNoteCommand() {
        assertEquals(
            LocalCommand.CreateNote("আগামীকাল বিদ্যুৎ বিল দিতে হবে"),
            parser.parse("নোট তৈরি করো: আগামীকাল বিদ্যুৎ বিল দিতে হবে")
        )
    }

    @Test
    fun parsesEnglishNoteCommand() {
        assertEquals(LocalCommand.CreateNote("Buy milk"), parser.parse("Create note: Buy milk"))
    }

    @Test
    fun emptyNoteAsksForContent() {
        assertEquals(LocalCommand.CreateNote(null), parser.parse("নোট তৈরি করো"))
    }

    @Test
    fun helpCommandIsRecognized() {
        assertEquals(LocalCommand.Help, parser.parse("সাহায্য"))
    }

    @Test
    fun unknownActionIsNotGuessed() {
        assertEquals(LocalCommand.Unknown, parser.parse("আমার ইমেইল পাঠিয়ে দাও"))
    }
}

class CapabilityPolicyTest {
    @Test
    fun registryRejectsDuplicateCapabilityIds() {
        val descriptor = CapabilityDescriptor(
            "notes.create", "Create note", OfflineBehavior.FULL_LOCAL, RiskLevel.LOW, false
        )
        val error = runCatching { CapabilityRegistry(listOf(descriptor, descriptor)) }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    @Test
    fun sentinelAllowsOnlyLowRiskWithoutApproval() {
        val sentinel = SentinelPolicyGateway()
        val low = CapabilityDescriptor(
            "notes.create", "Create note", OfflineBehavior.FULL_LOCAL, RiskLevel.LOW, false
        )
        val high = CapabilityDescriptor(
            "message.send", "Send message", OfflineBehavior.NETWORK_REQUIRED, RiskLevel.HIGH, true
        )
        assertTrue(sentinel.allows(low))
        assertFalse(sentinel.allows(high))
    }
}

class MotionReducerTest {
    @Test
    fun successIsOnlyAllowedAfterVerificationStarted() {
        val event = MotionEvent("task-1", 3, MotionEventType.VERIFICATION_PASSED)
        assertEquals(MotionState.EXECUTING, MotionReducer.reduce(MotionState.EXECUTING, event))
        assertEquals(MotionState.VERIFIED, MotionReducer.reduce(MotionState.VERIFYING, event))
    }
}
