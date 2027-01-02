package com.arm.aichat.internal

import com.arm.aichat.UnsupportedArchitectureException
import java.io.IOException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeModelLoadFailureMappingTest {
    @Test
    fun successHasNoFailure() {
        assertNull(nativeModelLoadFailure(0))
    }

    @Test
    fun genericNativeModelLoadFailureIsNotMisreportedAsUnsupportedArchitecture() {
        val failure = nativeModelLoadFailure(1)
        assertTrue(failure is IOException)
        assertFalse(failure is UnsupportedArchitectureException)
        assertTrue(failure?.message.orEmpty().contains("does not prove"))
    }

    @Test
    fun invalidContextAndRejectedQwenOverrideRemainDistinct() {
        assertTrue(nativeModelLoadFailure(2) is IllegalArgumentException)
        assertTrue(nativeModelLoadFailure(3) is IOException)
    }

    @Test
    fun unknownNativeStatusRemainsAQualifiedLoadFailure() {
        val failure = nativeModelLoadFailure(99)
        assertTrue(failure is IOException)
        assertFalse(failure is UnsupportedArchitectureException)
    }
}
