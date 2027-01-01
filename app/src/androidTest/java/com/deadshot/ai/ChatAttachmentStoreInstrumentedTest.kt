package com.deadshot.ai

import androidx.room.Room
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.deadshot.ai.core.data.ChatAttachmentStore
import com.deadshot.ai.core.data.ChatRepository
import com.deadshot.ai.core.data.ChatMessageEntity
import com.deadshot.ai.core.data.DeadshotDatabase
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream

@RunWith(AndroidJUnit4::class)
class ChatAttachmentStoreInstrumentedTest {

    @Test
    fun deleteForMessageRemovesEveryPrivateBlobAndMetadataRow() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(
            context,
            DeadshotDatabase::class.java
        ).allowMainThreadQueries().build()
        val messageId = "batch-cleanup-message"
        try {
            database.messages().insert(
                ChatMessageEntity(
                    id = messageId,
                    conversationId = "default",
                    role = "user",
                    content = "Import batch",
                    createdAt = 1L,
                    source = "chat"
                )
            )
            val store = ChatAttachmentStore(context, database.attachments())
            val first = store.importStream(
                messageId, "first.txt", "text/plain",
                ByteArrayInputStream("one".toByteArray())
            )
            val second = store.importStream(
                messageId, "second.txt", "text/plain",
                ByteArrayInputStream("two".toByteArray())
            )
            val firstFile = java.io.File(context.filesDir, "chat-attachments/" + first.relativePath)
            val secondFile = java.io.File(context.filesDir, "chat-attachments/" + second.relativePath)

            store.deleteForMessage(messageId)

            assertTrue(store.listForMessage(messageId).isEmpty())
            assertFalse(firstFile.exists())
            assertFalse(secondFile.exists())
            assertNotNull(database.messages().loadConversationHistory().single())
        } finally {
            database.close()
        }
    }

    @Test
    fun reconciliationRemovesOrphanBlobsAndPreservesTrackedAttachments() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(
            context,
            DeadshotDatabase::class.java
        ).allowMainThreadQueries().build()
        val messageId = "orphan-reconciliation-message"
        try {
            database.messages().insert(
                ChatMessageEntity(
                    id = messageId,
                    conversationId = "default",
                    role = "user",
                    content = "Reconcile files",
                    createdAt = 1L,
                    source = "chat"
                )
            )
            val store = ChatAttachmentStore(context, database.attachments())
            val tracked = store.importStream(
                messageId,
                "tracked.txt",
                "text/plain",
                ByteArrayInputStream("tracked".toByteArray())
            )
            val directory = java.io.File(context.filesDir, "chat-attachments")
            val orphan = java.io.File(directory, "interrupted-import.blob")
            val pending = java.io.File(directory, ".interrupted-import.pending")
            orphan.writeText("orphan")
            pending.writeText("partial")

            store.reconcileOrphanFiles()

            assertTrue(java.io.File(directory, tracked.relativePath).isFile)
            assertFalse(orphan.exists())
            assertFalse(pending.exists())
            assertEquals(listOf(tracked.id), store.listForMessage(messageId).map { it.id })
        } finally {
            database.close()
        }
    }

    @Test
    fun deleteCommitsMetadataRemovalBeforeBlobUnlinkFailure() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(
            context,
            DeadshotDatabase::class.java
        ).allowMainThreadQueries().build()
        val messageId = "delete-unlink-failure-message"
        var blockedBlob: java.io.File? = null
        try {
            database.messages().insert(
                ChatMessageEntity(
                    id = messageId,
                    conversationId = "default",
                    role = "user",
                    content = "Delete safely",
                    createdAt = 1L,
                    source = "chat"
                )
            )
            val store = ChatAttachmentStore(context, database.attachments())
            val attachment = store.importStream(
                messageId,
                "cannot-unlink.txt",
                "text/plain",
                ByteArrayInputStream("payload".toByteArray())
            )
            val blob = java.io.File(context.filesDir, "chat-attachments/" + attachment.relativePath)
            assertTrue(blob.delete())
            assertTrue(blob.mkdir())
            blockedBlob = blob
            java.io.File(blob, "blocker").writeText("prevent directory unlink")

            try {
                store.delete(attachment.id)
                throw AssertionError("Unlink failure must be surfaced.")
            } catch (expected: IllegalStateException) {
                assertTrue(expected.message.orEmpty().contains("metadata was removed"))
            }

            assertTrue(store.listForMessage(messageId).isEmpty())
        } finally {
            database.close()
            blockedBlob?.deleteRecursively()
        }
    }

    @Test
    fun safeRetryClonesVerifiedAttachmentsWithoutMutatingTheOriginalTurn() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(
            context,
            DeadshotDatabase::class.java
        ).allowMainThreadQueries().build()
        val sourceMessageId = "retry-source-" + System.nanoTime()
        val targetMessageId = "retry-target-" + System.nanoTime()
        val sourceBytes = "verified multimodal retry payload".toByteArray(Charsets.UTF_8)
        try {
            database.messages().insert(
                ChatMessageEntity(
                    id = sourceMessageId,
                    conversationId = "default",
                    role = "user",
                    content = "Original request",
                    createdAt = 1L,
                    source = "chat"
                )
            )
            database.messages().insert(
                ChatMessageEntity(
                    id = targetMessageId,
                    conversationId = "default",
                    role = "user",
                    content = "Safe retry",
                    createdAt = 2L,
                    source = "chat"
                )
            )
            val store = ChatAttachmentStore(context, database.attachments())
            val original = store.importStream(
                sourceMessageId,
                "original.mp4",
                "video/mp4",
                ByteArrayInputStream(sourceBytes)
            )

            val copied = store.copyForMessage(sourceMessageId, targetMessageId).single()

            assertTrue(copied.id != original.id)
            assertEquals(sourceMessageId, store.listForMessage(sourceMessageId).single().messageId)
            assertEquals(targetMessageId, copied.messageId)
            assertEquals(original.sizeBytes, copied.sizeBytes)
            assertEquals(original.sha256, copied.sha256)
            assertEquals(sourceBytes.toList(), store.open(copied).use { it.readBytes().toList() })
            assertEquals(sourceBytes.toList(), store.open(original).use { it.readBytes().toList() })
        } finally {
            runCatching { ChatAttachmentStore(context, database.attachments()).deleteForMessage(targetMessageId) }
            runCatching { ChatAttachmentStore(context, database.attachments()).deleteForMessage(sourceMessageId) }
            database.close()
        }
    }

    @Test
    fun largeMediaReferenceStaysFileBackedAndHashVerified() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(
            context,
            DeadshotDatabase::class.java
        ).allowMainThreadQueries().build()
        val messageId = "file-backed-media-reference"
        try {
            database.messages().insert(
                ChatMessageEntity(
                    id = messageId,
                    conversationId = "default",
                    role = "user",
                    content = "Inspect this video",
                    createdAt = 1L,
                    source = "chat"
                )
            )
            val store = ChatAttachmentStore(context, database.attachments())
            val bytes = ByteArray(256 * 1024) { (it % 251).toByte() }
            val attachment = store.importStream(
                messageId,
                "sample.mp4",
                "video/mp4",
                ByteArrayInputStream(bytes)
            )

            val media = store.referenceMedia(attachment)

            assertTrue(media.isFileBacked)
            assertTrue(media.bytes.isEmpty())
            assertEquals(attachment.sizeBytes, media.sizeBytes)
            assertEquals(attachment.sha256, media.sourceSha256)
            assertEquals(
                java.io.File(context.filesDir, "chat-attachments").canonicalPath,
                media.sourceFile?.parentFile?.canonicalPath
            )
        } finally {
            database.close()
        }
    }

    @Test
    fun duplicateMessageInsertCannotCascadeDeleteExistingAttachments() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(
            context,
            DeadshotDatabase::class.java
        ).allowMainThreadQueries().build()
        val messageId = "duplicate-message-integrity"
        try {
            database.messages().insert(
                ChatMessageEntity(
                    id = messageId,
                    conversationId = "default",
                    role = "user",
                    content = "original message",
                    createdAt = 1L,
                    source = "chat"
                )
            )
            val store = ChatAttachmentStore(context, database.attachments())
            val attachment = store.importStream(
                messageId,
                "keep.txt",
                "text/plain",
                ByteArrayInputStream("keep attachment".toByteArray())
            )

            val duplicateRejected = runCatching {
                database.messages().insert(
                    ChatMessageEntity(
                        id = messageId,
                        conversationId = "default",
                        role = "assistant",
                        content = "replacement must not happen",
                        createdAt = 2L,
                        source = "test"
                    )
                )
            }.isFailure

            assertTrue("Duplicate message IDs must be rejected, not REPLACE parent rows.", duplicateRejected)
            assertEquals(
                "original message",
                database.messages().loadConversationHistory().single().content
            )
            assertEquals(listOf(attachment.id), store.listForMessage(messageId).map { it.id })
            assertEquals(
                "keep attachment",
                store.open(attachment).use { String(it.readBytes()) }
            )
        } finally {
            database.close()
        }
    }

    @Test
    fun rejectsAttachmentWhosePrivateFileWasModifiedAfterImport() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(
            context,
            DeadshotDatabase::class.java
        ).allowMainThreadQueries().build()
        val messageId = "tamper-test-message"
        try {
            database.messages().insert(
                ChatMessageEntity(
                    id = messageId,
                    conversationId = "default",
                    role = "user",
                    content = "Check integrity",
                    createdAt = 1L,
                    source = "chat"
                )
            )
            val store = ChatAttachmentStore(context, database.attachments())
            val attachment = store.importStream(
                messageId,
                "evidence.txt",
                "text/plain",
                ByteArrayInputStream("original".toByteArray())
            )
            val file = java.io.File(
                context.filesDir,
                "chat-attachments/" + attachment.relativePath
            )
            file.writeText("tampered")
            try {
                store.open(attachment).use { it.readBytes() }
                throw AssertionError("Tampered attachment must not be opened.")
            } catch (expected: IllegalArgumentException) {
                assertTrue(expected.message.orEmpty().contains("SHA-256"))
            }
        } finally {
            database.close()
        }
    }

    @Test
    fun multiUriImportRollsBackEarlierBlobsWhenLaterUriCannotBeOpened() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, DeadshotDatabase::class.java)
            .allowMainThreadQueries().build()
        val messageId = "attachment-batch-rollback-" + System.nanoTime()
        val firstSource = java.io.File(context.cacheDir, "$messageId-first.txt")
        val missingSource = java.io.File(context.cacheDir, "$messageId-missing.txt")
        firstSource.writeText("first attachment")
        missingSource.delete()
        val directory = java.io.File(context.filesDir, "chat-attachments")
        val previousBlobs = directory.listFiles().orEmpty().filter { it.name.endsWith(".blob") }
            .map { it.name }.toSet()
        val store = ChatAttachmentStore(context, database.attachments())
        try {
            database.messages().insert(ChatMessageEntity(
                id = messageId, conversationId = "default", role = "user",
                content = "Import batch", createdAt = System.currentTimeMillis(), source = "chat"
            ))
            val result = runCatching {
                store.importUris(messageId, listOf(Uri.fromFile(firstSource), Uri.fromFile(missingSource)))
            }
            assertTrue("The second URI must fail to open.", result.isFailure)
            assertTrue("No partial metadata may survive.", store.listForMessage(messageId).isEmpty())
            val newBlobs = directory.listFiles().orEmpty().filter { it.name.endsWith(".blob") }
                .map { it.name }.filterNot(previousBlobs::contains)
            assertTrue("No blob from the failed batch may remain.", newBlobs.isEmpty())
        } finally {
            runCatching { store.deleteForMessage(messageId) }
            firstSource.delete()
            missingSource.delete()
            database.close()
        }
    }

    @Test
    fun roomDatabaseReopenPreservesAttachmentMetadataAndPrivateBlob() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "deadshot-attachment-reopen-" + System.nanoTime() + ".db"
        val messageId = "attachment-reopen-" + System.nanoTime()
        val bytes = "persisted attachment after database reopen".toByteArray(Charsets.UTF_8)
        val original = Room.databaseBuilder(context, DeadshotDatabase::class.java, databaseName).build()
        var reopened: DeadshotDatabase? = null
        var relativePath: String? = null
        try {
            original.messages().insert(ChatMessageEntity(
                id = messageId, conversationId = "default", role = "user",
                content = "Reopen attachment storage", createdAt = System.currentTimeMillis(), source = "chat"
            ))
            val imported = ChatAttachmentStore(context, original.attachments()).importStream(
                messageId, "reopen.txt", "text/plain", ByteArrayInputStream(bytes)
            )
            relativePath = imported.relativePath
            original.close()
            val reopenedDatabase = Room.databaseBuilder(context, DeadshotDatabase::class.java, databaseName).build()
            reopened = reopenedDatabase
            val restored = reopenedDatabase.attachments().listForMessage(messageId).single()
            assertEquals(imported.sha256, restored.sha256)
            assertEquals(imported.sizeBytes, restored.sizeBytes)
            ChatAttachmentStore(context, reopenedDatabase.attachments()).open(restored).use { input ->
                assertEquals(String(bytes, Charsets.UTF_8), String(input.readBytes(), Charsets.UTF_8))
            }
        } finally {
            runCatching { original.close() }
            reopened?.close()
            relativePath?.let { java.io.File(context.filesDir, "chat-attachments/$it").delete() }
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun streamsAttachmentToPrivateFileAndPersistsMetadata() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(
            context,
            DeadshotDatabase::class.java
        ).allowMainThreadQueries().build()
        val messageId = "attachment-test-message"
        val bytes = "DEADSHOT attachment payload".toByteArray(Charsets.UTF_8)

        try {
            database.messages().insert(
                ChatMessageEntity(
                    id = messageId,
                    conversationId = "default",
                    role = "user",
                    content = "Review this file",
                    createdAt = 1L,
                    source = "chat"
                )
            )
            val store = ChatAttachmentStore(context, database.attachments())
            val attachment = store.importStream(
                messageId,
                "../unsafe/name.txt",
                "text/plain",
                ByteArrayInputStream(bytes)
            )

            assertEquals(".._unsafe_name.txt", attachment.displayName)
            assertEquals(bytes.size.toLong(), attachment.sizeBytes)
            assertEquals(64, attachment.sha256.length)
            assertEquals(listOf(attachment.id), store.listForMessage(messageId).map { it.id })
            val recentMessage = ChatRepository(database.messages()).observeRecent().first().single()
            assertEquals(listOf(".._unsafe_name.txt"), recentMessage.attachments.map { it.displayName })
            assertEquals(
                bytes.toList(),
                store.open(attachment).use { it.readBytes().toList() }
            )
            assertTrue(store.delete(attachment.id))
            assertFalse(store.delete(attachment.id))
            assertTrue(store.listForMessage(messageId).isEmpty())
            assertNotNull(database.messages().loadConversationHistory().single())
        } finally {
            database.close()
        }
    }
}
