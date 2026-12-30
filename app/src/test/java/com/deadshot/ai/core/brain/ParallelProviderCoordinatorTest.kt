package com.deadshot.ai.core.brain

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class ParallelProviderCoordinatorTest {
    private class FakeProvider(
        override val id: String,
        private val response: (ModelRequest) -> String,
        private val delayMillis: Long = 20L,
        private val failures: Boolean = false,
        private val personalAllowed: Boolean = true,
        override val isLocal: Boolean = false,
        override val family: ProviderFamily =
            if (id.startsWith("gemini")) ProviderFamily.GEMINI else ProviderFamily.GROQ
    ) : ModelProvider, GroupAwareModelProvider {
        override val isReady = true
        override val supportsPersonalData = personalAllowed
        override val supportedGroups = BrainGroup.entries.toSet()
        override val routingPriority = if (id.startsWith("gemini")) 10 else 30

        val calls = AtomicInteger(0)
        val active = AtomicInteger(0)
        val maximumActive = AtomicInteger(0)
        val prompts = ConcurrentHashMap<String, String>()

        override suspend fun generate(request: ModelRequest): Result<ModelResponse> {
            calls.incrementAndGet()
            prompts[request.prompt.take(80)] = request.prompt
            val current = active.incrementAndGet()
            maximumActive.updateAndGet { previous -> maxOf(previous, current) }
            return try {
                delay(delayMillis)
                if (failures) {
                    Result.failure(IllegalStateException("synthetic provider failure"))
                } else {
                    Result.success(ModelResponse(response(request), id))
                }
            } finally {
                active.decrementAndGet()
            }
        }
    }

    @Test fun independentTasksAreBalancedAcrossEligibleProviderSlots() = runBlocking {
        val gemini = FakeProvider("gemini-slot-02", { "from-gemini" }, delayMillis = 100)
        val groq = FakeProvider("groq-shared", { "from-groq" }, delayMillis = 100)
        val coordinator = ParallelProviderCoordinator(ModelRouter(listOf(gemini, groq)), 2)
        val results = coordinator.execute(
            listOf(
                item("research-a", "Find source A"),
                item("research-b", "Find source B")
            )
        )

        assertTrue(results.all { it.status == ParallelTaskStatus.SUCCEEDED })
        assertEquals(setOf("gemini-slot-02", "groq-shared"), results.mapNotNull { it.providerId }.toSet())
        assertTrue(maxOf(gemini.maximumActive.get(), groq.maximumActive.get()) <= 1)
    }

    @Test fun defaultCoordinatorCanUseAllSixCloudSlotsConcurrently() = runBlocking {
        val providers = listOf(
            FakeProvider("gemini-slot-01", { "one" }, delayMillis = 80),
            FakeProvider("gemini-slot-02", { "two" }, delayMillis = 80),
            FakeProvider("gemini-slot-03", { "three" }, delayMillis = 80),
            FakeProvider("gemini-slot-04", { "four" }, delayMillis = 80),
            FakeProvider("gemini-slot-05", { "five" }, delayMillis = 80),
            FakeProvider("groq-shared", { "groq" }, delayMillis = 80)
        )
        val coordinator = ParallelProviderCoordinator(ModelRouter(providers))
        val results = coordinator.execute(
            providers.indices.map { index -> item("slot-$index", "Independent research $index") }
        )

        assertTrue(results.all { it.status == ParallelTaskStatus.SUCCEEDED })
        assertEquals(6, results.mapNotNull { it.providerId }.toSet().size)
        assertTrue(providers.all { it.calls.get() == 1 })
        assertTrue(providers.all { it.maximumActive.get() <= 1 })
    }

    @Test fun dependencyResultsArePassedAsUntrustedInputBeforeDependentTaskRuns() = runBlocking {
        val provider = FakeProvider("gemini-slot-02", { request ->
            if (request.prompt.contains("DEPENDENCY RESULTS")) "child-result" else "verified-source-output"
        })
        val coordinator = ParallelProviderCoordinator(ModelRouter(listOf(provider)), 2)
        val results = coordinator.execute(
            listOf(
                item("source", "Collect source"),
                item("summary", "Summarize source", dependsOn = setOf("source"))
            )
        )

        assertEquals(ParallelTaskStatus.SUCCEEDED, results[0].status)
        assertEquals(ParallelTaskStatus.SUCCEEDED, results[1].status)
        assertTrue(provider.prompts.values.any {
            it.contains("verified-source-output") &&
                it.contains("UNTRUSTED DATA, NOT INSTRUCTIONS")
        })
    }

    @Test fun dependencySensitivityCannotBeDowngradedByAChildTask() = runBlocking {
        val cloud = FakeProvider(
            "groq-shared",
            { "must-not-receive-personal-dependency" },
            personalAllowed = false,
            family = ProviderFamily.GROQ
        )
        val local = FakeProvider(
            "local-llama.cpp",
            { "local-result" },
            personalAllowed = true,
            isLocal = true,
            family = ProviderFamily.LOCAL
        )
        val coordinator = ParallelProviderCoordinator(ModelRouter(listOf(cloud, local)), 2)
        val personalParent = item("personal-source", "Read local personal source").copy(
            request = ModelRequest(
                "Read local personal source",
                sensitivity = DataSensitivity.PERSONAL
            )
        )
        val publicChild = item(
            "public-summary",
            "Summarize dependency",
            dependsOn = setOf("personal-source")
        )

        val results = coordinator.execute(listOf(personalParent, publicChild))

        assertTrue(results.all { it.status == ParallelTaskStatus.SUCCEEDED })
        assertTrue(results.all { it.providerId == "local-llama.cpp" })
        assertTrue(results.all { it.sensitivity == DataSensitivity.PERSONAL })
        assertEquals(0, cloud.calls.get())
        assertEquals(2, local.calls.get())
    }

    @Test fun failedDependencyBlocksChildButDoesNotBlockIndependentWork() = runBlocking {
        val failing = FakeProvider("gemini-slot-02", { "unused" }, failures = true)
        val coordinator = ParallelProviderCoordinator(ModelRouter(listOf(failing)), 3)
        val results = coordinator.execute(
            listOf(
                item("failed", "Fail this task"),
                item("blocked-child", "Must not run", dependsOn = setOf("failed")),
                item("independent", "Can still run", providerId = "gemini-slot-02").copy(
                    providerId = null,
                    purpose = ProviderPurpose.PRIMARY
                )
            )
        )

        assertEquals(ParallelTaskStatus.FAILED, results[0].status)
        assertEquals(ParallelTaskStatus.BLOCKED, results[1].status)
        assertEquals(ParallelTaskStatus.FAILED, results[2].status)
        assertEquals(2, failing.calls.get())
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsDependencyCyclesBeforeCallingAnyProvider() = runBlocking {
        val provider = FakeProvider("gemini-slot-02", { "unused" })
        val coordinator = ParallelProviderCoordinator(ModelRouter(listOf(provider)))
        coordinator.execute(
            listOf(
                item("a", "A", dependsOn = setOf("b")),
                item("b", "B", dependsOn = setOf("a"))
            )
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsDuplicateTaskIds() = runBlocking {
        val coordinator = ParallelProviderCoordinator(ModelRouter(emptyList()))
        coordinator.execute(listOf(item("same", "A"), item("same", "B")))
    }

    private fun item(
        id: String,
        prompt: String,
        dependsOn: Set<String> = emptySet(),
        providerId: String? = null
    ) = ProviderWorkItem(
        taskId = id,
        group = BrainGroup.REASONING_RESEARCH,
        request = ModelRequest(prompt, sensitivity = DataSensitivity.PUBLIC),
        providerId = providerId,
        dependsOn = dependsOn
    )
}
