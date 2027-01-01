package com.deadshot.ai

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.deadshot.ai.core.data.ChatAttachmentEntity
import com.deadshot.ai.core.data.DeadshotDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChatAttachmentMigrationInstrumentedTest {
    @Test
    fun migratesSchemaV1WithoutLosingExistingMessages() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "deadshot-migration-" + System.nanoTime() + ".db"
        val legacy = context.openOrCreateDatabase(databaseName, Context.MODE_PRIVATE, null)
        try {
            legacy.execSQL(
                """
                CREATE TABLE IF NOT EXISTS \`chat_messages\` (
                    \`id\` TEXT NOT NULL,
                    \`conversationId\` TEXT NOT NULL,
                    \`role\` TEXT NOT NULL,
                    \`content\` TEXT NOT NULL,
                    \`createdAt\` INTEGER NOT NULL,
                    \`source\` TEXT NOT NULL,
                    PRIMARY KEY(\`id\`)
                )
                """.trimIndent()
            )
            legacy.execSQL("CREATE INDEX IF NOT EXISTS \`index_chat_messages_createdAt\` ON \`chat_messages\` (\`createdAt\`)")
            legacy.execSQL(
                """
                CREATE TABLE IF NOT EXISTS \`local_notes\` (
                    \`id\` TEXT NOT NULL,
                    \`content\` TEXT NOT NULL,
                    \`createdAt\` INTEGER NOT NULL,
                    PRIMARY KEY(\`id\`)
                )
                """.trimIndent()
            )
            legacy.execSQL("CREATE INDEX IF NOT EXISTS \`index_local_notes_createdAt\` ON \`local_notes\` (\`createdAt\`)")
            legacy.execSQL(
                """
                CREATE TABLE IF NOT EXISTS \`execution_receipts\` (
                    \`taskId\` TEXT NOT NULL,
                    \`capabilityId\` TEXT NOT NULL,
                    \`status\` TEXT NOT NULL,
                    \`evidence\` TEXT NOT NULL,
                    \`createdAt\` INTEGER NOT NULL,
                    PRIMARY KEY(\`taskId\`)
                )
                """.trimIndent()
            )
            legacy.execSQL(
                "INSERT INTO \`chat_messages\` VALUES ('legacy-message', 'default', 'user', 'keep this history', 1, 'legacy')"
            )
            legacy.version = 1
        } finally {
            legacy.close()
        }

        val migrated = Room.databaseBuilder(
            context,
            DeadshotDatabase::class.java,
            databaseName
        ).addMigrations(DeadshotDatabase.MIGRATION_1_2).build()

        try {
            val history = migrated.messages().loadConversationHistory()
            assertEquals(1, history.size)
            assertEquals("legacy-message", history.single().id)
            assertEquals("keep this history", history.single().content)

            migrated.attachments().insert(
                ChatAttachmentEntity(
                    id = "migrated-attachment",
                    messageId = "legacy-message",
                    displayName = "proof.txt",
                    mimeType = "text/plain",
                    sizeBytes = 4L,
                    sha256 = "a".repeat(64),
                    relativePath = "proof.blob",
                    createdAt = 2L
                )
            )
            assertEquals(
                listOf("migrated-attachment"),
                migrated.attachments().listForMessage("legacy-message").map { it.id }
            )
            assertTrue(migrated.openHelper.writableDatabase.version == 2)
        } finally {
            migrated.close()
            context.deleteDatabase(databaseName)
        }
    }
}
