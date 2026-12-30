package com.deadshot.ai.core.brain

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class ModelRouterConcurrencyTest {
    @Test fun sharedLimiterCapsAllCallersAtSixAndSerializesEachProvider() = runBlocking {
        val router = ModelRouter(emptyList())
        val active = AtomicInteger(0)
        val maximumActive = AtomicInteger(0)
        val providerActive = java.util.concurrent.ConcurrentHashMap<String, AtomicInteger>()
        val providerMaximum = java.util.concurrent.ConcurrentHashMap<String, AtomicInteger>()

        (0 until 18).map { index ->
            async {
                val providerId = "provider-${index % 6}"
                router.withProviderPermit(providerId) {
                    val globalNow = active.incrementAndGet()
                    maximumActive.updateAndGet { old -> maxOf(old, globalNow) }
                    val perProvider = providerActive.getOrPut(providerId) { AtomicInteger(0) }
                    val localNow = perProvider.incrementAndGet()
                    providerMaximum.getOrPut(providerId) { AtomicInteger(0) }
                        .updateAndGet { old -> maxOf(old, localNow) }
                    delay(40)
                    perProvider.decrementAndGet()
                    active.decrementAndGet()
                }
            }
        }.awaitAll()

        assertTrue(maximumActive.get() <= ModelRouter.MAX_CONCURRENT_PROVIDER_REQUESTS)
        assertTrue(maximumActive.get() == ModelRouter.MAX_CONCURRENT_PROVIDER_REQUESTS)
        assertTrue(providerMaximum.values.all { it.get() == 1 })
    }
}
