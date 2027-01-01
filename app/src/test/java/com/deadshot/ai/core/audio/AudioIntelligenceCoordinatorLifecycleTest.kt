package com.deadshot.ai.core.audio

import java.io.Closeable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioIntelligenceCoordinatorLifecycleTest {
    private class FakeProcessor(
        private val failOnClose: Boolean = false
    ) : AudioFrameProcessor, Closeable {
        var closeCalls = 0
            private set

        override fun onAudioFrame(samples: FloatArray, sampleRate: Int) = Unit

        override fun close() {
            closeCalls += 1
            if (failOnClose) throw IllegalStateException("simulated native release failure")
        }
    }

    @Test
    fun oneNativeCloseFailureDoesNotLeakOtherProcessorsOrBusRegistration() {
        val wakeWord = FakeProcessor(failOnClose = true)
        val commandVad = FakeProcessor()
        val environment = FakeProcessor()
        val registeredBefore = AudioFrameBus.processorCount()
        val coordinator = AudioIntelligenceCoordinator(
            wakeWordProcessor = wakeWord,
            commandVadProcessor = commandVad,
            environmentProcessor = environment,
            onWakeWord = {}
        )

        coordinator.attach()
        assertEquals(registeredBefore + 1, AudioFrameBus.processorCount())

        coordinator.close()
        coordinator.close()

        assertEquals(1, wakeWord.closeCalls)
        assertEquals(1, commandVad.closeCalls)
        assertEquals(1, environment.closeCalls)
        assertEquals(registeredBefore, AudioFrameBus.processorCount())
        assertFalse(AudioFrameBus.processorCount() > registeredBefore)
    }

    @Test
    fun closedCoordinatorCannotBeAttachedAgain() {
        val wakeWord = FakeProcessor()
        val commandVad = FakeProcessor()
        val coordinator = AudioIntelligenceCoordinator(
            wakeWordProcessor = wakeWord,
            commandVadProcessor = commandVad,
            environmentProcessor = null,
            onWakeWord = {}
        )
        coordinator.close()

        val failure = org.junit.Assert.assertThrows(IllegalStateException::class.java) {
            coordinator.attach()
        }

        assertTrue(failure.message.orEmpty().contains("closed"))
    }
}
