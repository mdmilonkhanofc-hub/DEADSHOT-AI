package com.deadshot.ai

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.deadshot.ai.core.memory.EncryptedMemoryStore
import com.deadshot.ai.core.security.ApiKeyVault
import com.deadshot.ai.core.board.EncryptedBoardMeetingStore
import com.deadshot.ai.core.character.EncryptedDebateSessionStore
import com.deadshot.ai.core.scheduling.EncryptedOwnerScheduleStore
import com.deadshot.ai.core.scheduling.OwnerScheduleStatus
import com.deadshot.ai.core.scheduling.OwnerScheduledTask
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class EncryptedStoreConcurrencyInstrumentedTest {
    @Test
    fun independentStoreInstancesDoNotLoseConcurrentMemoryOrScheduleWrites() = runBlocking {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val isolatedDirectory = File(
            target.cacheDir,
            "phase3-encrypted-store-${UUID.randomUUID()}"
        ).apply {
            check(mkdirs()) { "Could not create isolated test storage." }
        }
        val isolatedContext = IsolatedFilesContext(target, isolatedDirectory)

        try {
            val memory = EncryptedMemoryStore(isolatedContext)
            coroutineScope {
                (0 until WRITE_COUNT).map { index ->
                    async(Dispatchers.IO) {
                        EncryptedMemoryStore(isolatedContext).save(
                            text = "isolated concurrent memory entry $index",
                            category = "phase3-test"
                        )
                    }
                }.awaitAll()
            }
            assertEquals(WRITE_COUNT, memory.list().size)

            val schedules = EncryptedOwnerScheduleStore(isolatedContext)
            val now = System.currentTimeMillis()
            val taskIds = (0 until WRITE_COUNT).map {
                "phase3-${UUID.randomUUID().toString().take(12)}"
            }
            coroutineScope {
                taskIds.mapIndexed { index, id ->
                    async(Dispatchers.IO) {
                        EncryptedOwnerScheduleStore(isolatedContext).put(
                            OwnerScheduledTask(
                                id = id,
                                command = "isolated concurrent scheduled task $index",
                                runAtEpochMillis = now + 60_000L + index,
                                intervalMillis = null,
                                requiresNetwork = false,
                                enabled = true,
                                status = OwnerScheduleStatus.SCHEDULED,
                                createdAtEpochMillis = now
                            )
                        )
                    }
                }.awaitAll()
            }
            assertEquals(taskIds.toSet(), schedules.list().map { it.id }.toSet())
        } finally {
            check(isolatedDirectory.deleteRecursively()) {
                "Isolated encrypted-store test data could not be removed."
            }
        }
    }

    @Test
    fun corruptEncryptedStateFailsClosedWithoutDeletingExistingBytes() = runBlocking {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val isolatedDirectory = File(
            target.cacheDir,
            "phase3-corrupt-store-${UUID.randomUUID()}"
        ).apply { check(mkdirs()) }
        val isolatedContext = IsolatedFilesContext(target, isolatedDirectory)
        val corruptBytes = byteArrayOf(0x01, 0x02, 0x03, 0x04)

        try {
            val vault = ApiKeyVault(isolatedContext)
            vault.put("phase3-provider", "phase3-test-secret-value")
            val vaultFile = File(isolatedDirectory, "secure/provider-keys.v1")
            vaultFile.writeBytes(corruptBytes)
            assertTrue(runCatching { vault.getForAdapter("phase3-provider") }.isFailure)
            assertArrayEquals(corruptBytes, vaultFile.readBytes())

            val memory = EncryptedMemoryStore(isolatedContext)
            memory.save("preserve this encrypted memory", category = "phase3-test")
            val memoryFile = File(isolatedDirectory, "secure/personal-memory.v1")
            memoryFile.writeBytes(corruptBytes)
            assertTrue(runCatching { memory.list() }.isFailure)
            assertArrayEquals(corruptBytes, memoryFile.readBytes())

            val schedules = EncryptedOwnerScheduleStore(isolatedContext)
            val now = System.currentTimeMillis()
            schedules.put(
                OwnerScheduledTask(
                    id = "phase3-corrupt-schedule",
                    command = "preserve this scheduled command",
                    runAtEpochMillis = now + 60_000L,
                    intervalMillis = null,
                    requiresNetwork = false,
                    enabled = true,
                    status = OwnerScheduleStatus.SCHEDULED,
                    createdAtEpochMillis = now
                )
            )
            val scheduleFile = File(isolatedDirectory, "secure/owner-schedules.v1")
            scheduleFile.writeBytes(corruptBytes)
            assertTrue(runCatching { schedules.list() }.isFailure)
            assertArrayEquals(corruptBytes, scheduleFile.readBytes())

            val board = EncryptedBoardMeetingStore(isolatedContext)
            board.saveAll(emptyList())
            val boardFile = File(isolatedDirectory, "secure/board-meetings.v1")
            boardFile.writeBytes(corruptBytes)
            assertTrue(runCatching { board.loadAll() }.isFailure)
            assertArrayEquals(corruptBytes, boardFile.readBytes())

            val debate = EncryptedDebateSessionStore(isolatedContext)
            debate.saveAll(emptyList())
            val debateFile = File(isolatedDirectory, "secure/debate-sessions.v1")
            debateFile.writeBytes(corruptBytes)
            assertTrue(runCatching { debate.loadAll() }.isFailure)
            assertArrayEquals(corruptBytes, debateFile.readBytes())
        } finally {
            check(isolatedDirectory.deleteRecursively()) {
                "Isolated encrypted-store test data could not be removed."
            }
        }
    }

    private class IsolatedFilesContext(
        base: Context,
        private val isolatedDirectory: File
    ) : ContextWrapper(base) {
        override fun getApplicationContext(): Context = this
        override fun getFilesDir(): File = isolatedDirectory
    }

    private companion object {
        const val WRITE_COUNT = 8
    }
}
