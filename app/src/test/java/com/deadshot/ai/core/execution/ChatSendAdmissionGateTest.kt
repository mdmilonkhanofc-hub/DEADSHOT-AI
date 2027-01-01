package com.deadshot.ai.core.execution

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatSendAdmissionGateTest {
    @Test
    fun concurrentSendAttemptsAdmitExactlyOneRequest() {
        val gate = ChatSendAdmissionGate()
        val workers = 24
        val executor = Executors.newFixedThreadPool(workers)
        val ready = CountDownLatch(workers)
        val start = CountDownLatch(1)
        val attemptsFinished = CountDownLatch(workers)
        val releaseWinner = CountDownLatch(1)
        val winners = AtomicInteger(0)

        try {
            val futures = (0 until workers).map {
                executor.submit {
                    ready.countDown()
                    check(start.await(5, TimeUnit.SECONDS))
                    try {
                        if (gate.tryAcquire()) {
                            winners.incrementAndGet()
                            check(releaseWinner.await(5, TimeUnit.SECONDS))
                        }
                    } finally {
                        attemptsFinished.countDown()
                        if (gateHeldByCurrentAttempt.get()) {
                            gate.release()
                            gateHeldByCurrentAttempt.set(false)
                        }
                    }
                }
            }

            assertTrue("All worker threads should be ready.", ready.await(5, TimeUnit.SECONDS))
            start.countDown()
            assertTrue("All send attempts should finish admission.", attemptsFinished.await(5, TimeUnit.SECONDS))
            assertEquals(1, winners.get())
            releaseWinner.countDown()
            futures.forEach { it.get(5, TimeUnit.SECONDS) }

            assertTrue("Gate should be reusable after the winning request completes.", gate.tryAcquire())
            gate.release()
        } finally {
            releaseWinner.countDown()
            executor.shutdownNow()
        }
    }

    private val gateHeldByCurrentAttempt = ThreadLocal.withInitial { false }
}
