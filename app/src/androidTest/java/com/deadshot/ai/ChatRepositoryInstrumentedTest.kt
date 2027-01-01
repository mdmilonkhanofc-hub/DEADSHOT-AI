package com.deadshot.ai

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.deadshot.ai.core.data.ChatMessageEntity
import com.deadshot.ai.core.data.ChatRepository
import com.deadshot.ai.core.data.DeadshotDatabase
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChatRepositoryInstrumentedTest {
    @Test
    fun userAndAssistantTurnsArePersistedAndReadChronologically() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(
            context,
            DeadshotDatabase::class.java
        ).allowMainThreadQueries().build()

        try {
            val repository = ChatRepository(database.messages())
            repository.add("user", "first request", "chat")
            delay(2)
            repository.add("assistant", "provider response", "assistant-response")

            val history = repository.fullConversationHistory()
            assertTrue(history.indexOf("[USER] first request") < history.indexOf("[ASSISTANT] provider response"))
            assertEquals(
                listOf("first request", "provider response"),
                repository.observeRecent(limit = 10).first().map { it.content }
            )
            assertEquals(2, database.messages().loadConversationHistory().size)
        } finally {
            database.close()
        }
    }

    @Test
    fun persistedConversationSurvivesDatabaseCloseAndReopen() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "deadshot-chat-reopen-" + System.nanoTime() + ".db"
        var database: com.deadshot.ai.core.data.DeadshotDatabase? = null

        try {
            database = Room.databaseBuilder(
                context,
                DeadshotDatabase::class.java,
                databaseName
            ).addMigrations(DeadshotDatabase.MIGRATION_1_2).build()

            val repository = ChatRepository(database.messages())
            repository.add("user", "persist this request", "chat")
            delay(2)
            repository.add("assistant", "persist this response", "assistant-response")
            database.close()
            database = null

            database = Room.databaseBuilder(
                context,
                DeadshotDatabase::class.java,
                databaseName
            ).addMigrations(DeadshotDatabase.MIGRATION_1_2).build()

            val restored = ChatRepository(database.messages())
            val history = restored.fullConversationHistory()
            assertTrue(history.indexOf("[USER] persist this request") < history.indexOf("[ASSISTANT] persist this response"))
            assertEquals(
                listOf("persist this request", "persist this response"),
                restored.observeRecent(limit = 10).first().map { it.content }
            )
        } finally {
            database?.close()
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun equalTimestampMessagesKeepDatabaseInsertionOrder() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            DeadshotDatabase::class.java
        ).allowMainThreadQueries().build()
        try {
            val timestamp = 42L
            database.messages().insert(
                ChatMessageEntity("first", "default", "user", "first message", timestamp, "chat")
            )
            database.messages().insert(
                ChatMessageEntity("second", "default", "assistant", "second message", timestamp, "assistant-response")
            )

            val repository = ChatRepository(database.messages())
            assertEquals(
                listOf("first message", "second message"),
                repository.observeRecent(limit = 10).first().map { it.content }
            )
            assertTrue(
                repository.fullConversationHistory().indexOf("[USER] first message") <
                    repository.fullConversationHistory().indexOf("[ASSISTANT] second message")
            )
        } finally {
            database.close()
        }
    }

    @Test
    fun fullModelHistoryIsNotTruncatedByTheRecentUiWindow() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(
            context,
            DeadshotDatabase::class.java
        ).allowMainThreadQueries().build()

        try {
            val dao = database.messages()
            repeat(320) { index ->
                dao.insert(
                    ChatMessageEntity(
                        id = "message-%03d".format(index),
                        conversationId = "default",
                        role = if (index % 2 == 0) "user" else "assistant",
                        content = "message-$index",
                        createdAt = index.toLong() + 1L,
                        source = "instrumented-test"
                    )
                )
            }

            val repository = ChatRepository(dao)
            val history = repository.fullConversationHistory()
            assertTrue(history.contains("[USER] message-0"))
            assertTrue(history.contains("[ASSISTANT] message-319"))
            assertEquals(320, dao.loadConversationHistory().size)
            assertEquals(
                (70..319).map { "message-$it" },
                repository.observeRecent(limit = 250).first().map { it.content }
            )
        } finally {
            database.close()
        }
    }
}
