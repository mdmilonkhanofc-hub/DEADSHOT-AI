package com.deadshot.ai.core.brain

import com.deadshot.ai.core.providers.ProviderRequestException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap

enum class ParallelTaskStatus { SUCCEEDED, FAILED, BLOCKED }

data class ProviderWorkItem(
    val taskId: String,
    val group: BrainGroup,
    val request: ModelRequest,
    /** Null selects the group's primary provider; explicit IDs are used for review/verification. */
    val providerId: String? = null
)

data class ProviderWorkResult(
    val taskId: String,
    val providerId: String?,
    val status: ParallelTaskStatus,
    val response: ModelResponse? = null,
    val failureReason: String? = null,
    val elapsedMillis: Long = 0L
)

/**
 * Bounded fan-out for genuinely independent subtasks. A provider is serialized per slot,
 * and the whole device/network is bounded to three simultaneous calls by default.
 * This service never merges outputs or executes tools; the caller must aggregate and verify.
 */
class ParallelProviderCoordinator(
    private val router: ModelRouter,
    private val maxConcurrentRequests: Int = DEFAULT_MAX_CONCURRENT_REQUESTS
) {
    private val globalPermits = Semaphore(maxConcurrentRequests)
    private val providerLocks = ConcurrentHashMap<String, Mutex>()

    init {
        require(maxConcurrentRequests in 1..MAX_ALLOWED_CONCURRENT_REQUESTS)
    }

    suspend fun execute(items: List<ProviderWorkItem>): List<ProviderWorkResult> {
        require(items.size <= MAX_TASKS_PER_DISPATCH) {
            "A parallel dispatch may contain at most $MAX_TASKS_PER_DISPATCH tasks."
        }
        require(items.map { it.taskId }.distinct().size == items.size) {
            "Parallel task IDs must be unique within one dispatch."
        }
        require(items.all { it.taskId.isNotBlank() && it.request.prompt.isNotBlank() }) {
            "Each parallel task needs a stable ID and non-empty prompt."
        }

        return coroutineScope {
            items.map { item ->
                async {
                    globalPermits.withPermit {
                        executeOne(item)
                    }
                }
            }.awaitAll()
        }
    }

    private suspend fun executeOne(item: ProviderWorkItem): ProviderWorkResult {
        val request = item.request.copy(group = item.group)
        val provider = if (item.providerId == null) {
            router.candidates(request).firstOrNull()
        } else {
            router.providerFor(request, item.providerId)
        } ?: return ProviderWorkResult(
            taskId = item.taskId,
            providerId = item.providerId,
            status = ParallelTaskStatus.BLOCKED,
            failureReason = "No ready provider is permitted for group ${item.group.id} and this data scope."
        )

        val started = System.nanoTime()
        val lock = providerLocks.getOrPut(provider.id) { Mutex() }
        return try {
            val response = lock.withLock {
                provider.generate(request).getOrElse { throw it }
            }
            require(response.providerId == provider.id) { "Provider identity mismatch." }
            require(response.text.isNotBlank()) { "Provider returned an empty response." }
            ProviderWorkResult(
                taskId = item.taskId,
                providerId = provider.id,
                status = ParallelTaskStatus.SUCCEEDED,
                response = response,
                elapsedMillis = elapsedMillis(started)
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            val message = when (failure) {
                is ProviderRequestException -> failure.message ?: failure.type.name
                else -> failure.message ?: failure.javaClass.simpleName
            }
            ProviderWorkResult(
                taskId = item.taskId,
                providerId = provider.id,
                status = ParallelTaskStatus.FAILED,
                failureReason = message.take(500),
                elapsedMillis = elapsedMillis(started)
            )
        }
    }

    private fun elapsedMillis(startedNanos: Long): Long =
        ((System.nanoTime() - startedNanos).coerceAtLeast(0L) / 1_000_000L)

    companion object {
        const val DEFAULT_MAX_CONCURRENT_REQUESTS = 3
        const val MAX_ALLOWED_CONCURRENT_REQUESTS = 5
        const val MAX_TASKS_PER_DISPATCH = 12
    }
}
