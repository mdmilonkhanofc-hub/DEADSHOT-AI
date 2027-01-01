package com.deadshot.ai.core.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

@Entity(tableName = "chat_messages", indices = [Index(value = ["createdAt"])])
data class ChatMessageEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val role: String,
    val content: String,
    val createdAt: Long,
    val source: String
)

@Entity(
    tableName = "chat_attachments",
    foreignKeys = [
        ForeignKey(
            entity = ChatMessageEntity::class,
            parentColumns = ["id"],
            childColumns = ["messageId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["messageId"]), Index(value = ["createdAt"])]
)
data class ChatAttachmentEntity(
    @PrimaryKey val id: String,
    val messageId: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256: String,
    /** File name relative to the app-private chat-attachments directory; never a user URI. */
    val relativePath: String,
    val createdAt: Long
)

@Entity(tableName = "local_notes", indices = [Index(value = ["createdAt"])])
data class LocalNoteEntity(
    @PrimaryKey val id: String,
    val content: String,
    val createdAt: Long
)

@Entity(tableName = "execution_receipts")
data class TaskReceiptEntity(
    @PrimaryKey val taskId: String,
    val capabilityId: String,
    val status: String,
    val evidence: String,
    val createdAt: Long
)

data class ChatMessageWithAttachments(
    @Embedded val message: ChatMessageEntity,
    @Relation(parentColumn = "id", entityColumn = "messageId")
    val attachments: List<ChatAttachmentEntity>
)

@Dao
interface ChatMessageDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(item: ChatMessageEntity)

    @Query("SELECT * FROM chat_messages ORDER BY createdAt DESC, rowid DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<ChatMessageEntity>>

    @Transaction
    @Query("SELECT * FROM chat_messages ORDER BY createdAt DESC, rowid DESC LIMIT :limit")
    fun observeRecentWithAttachments(limit: Int): Flow<List<ChatMessageWithAttachments>>

    /** Full chronological conversation history for model context; no fixed row-count cap. */
    @Query("SELECT * FROM chat_messages WHERE conversationId = 'default' ORDER BY createdAt ASC, rowid ASC")
    suspend fun loadConversationHistory(): List<ChatMessageEntity>

    @Query("UPDATE chat_messages SET content = :content WHERE id = :id")
    suspend fun updateContent(id: String, content: String)
}

@Dao
interface ChatAttachmentDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(item: ChatAttachmentEntity)

    @Query("SELECT * FROM chat_attachments WHERE messageId = :messageId ORDER BY createdAt ASC")
    suspend fun listForMessage(messageId: String): List<ChatAttachmentEntity>

    @Query("SELECT * FROM chat_attachments")
    suspend fun listAll(): List<ChatAttachmentEntity>

    @Query("SELECT * FROM chat_attachments WHERE id = :id LIMIT 1")
    suspend fun findById(id: String): ChatAttachmentEntity?

    @Query("DELETE FROM chat_attachments WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM chat_attachments WHERE messageId = :messageId")
    suspend fun deleteForMessage(messageId: String)
}

@Dao
interface LocalNoteDao {
    @Insert
    suspend fun insert(item: LocalNoteEntity)

    @Query("SELECT * FROM local_notes WHERE id = :id LIMIT 1")
    suspend fun findById(id: String): LocalNoteEntity?
}

@Dao
interface TaskReceiptDao {
    @Insert
    suspend fun insert(item: TaskReceiptEntity)

    @Query("SELECT * FROM execution_receipts WHERE taskId = :id LIMIT 1")
    suspend fun findById(id: String): TaskReceiptEntity?
}

@Database(
    entities = [
        ChatMessageEntity::class,
        ChatAttachmentEntity::class,
        LocalNoteEntity::class,
        TaskReceiptEntity::class
    ],
    version = 2,
    exportSchema = true
)
abstract class DeadshotDatabase : RoomDatabase() {
    abstract fun messages(): ChatMessageDao
    abstract fun attachments(): ChatAttachmentDao
    abstract fun notes(): LocalNoteDao
    abstract fun receipts(): TaskReceiptDao

    companion object {
        /** Adds file metadata only; existing messages and their IDs remain untouched. */
        val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(database: androidx.sqlite.db.SupportSQLiteDatabase) {
                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `chat_attachments` (
                        `id` TEXT NOT NULL,
                        `messageId` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `sha256` TEXT NOT NULL,
                        `relativePath` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`messageId`) REFERENCES `chat_messages`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_chat_attachments_messageId` ON `chat_attachments` (`messageId`)"
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_chat_attachments_createdAt` ON `chat_attachments` (`createdAt`)"
                )
            }
        }
    }
}

data class ChatMessage(
    val id: String,
    val role: String,
    val content: String,
    val createdAt: Long,
    val source: String,
    val attachments: List<ChatAttachmentEntity> = emptyList()
)

object ConversationHistoryFormatter {
    /** Formats every supplied message in order without an app-imposed count or character cap. */
    fun format(messages: List<ChatMessage>): String = buildString {
        messages.forEach { message ->
            append('[').append(message.role.uppercase()).append("] ")
            appendLine(message.content)
            appendLine()
        }
    }.trimEnd()
}

class ChatRepository(private val dao: ChatMessageDao) {
    fun observeRecent(limit: Int = 250): Flow<List<ChatMessage>> =
        dao.observeRecentWithAttachments(limit).map { rows ->
            rows.asReversed().map { row ->
                val message = row.message
                ChatMessage(
                    message.id,
                    message.role,
                    message.content,
                    message.createdAt,
                    message.source,
                    row.attachments
                )
            }
        }

    /**
     * Return the entire persisted default conversation as chronological context.
     * The UI's recent-message window is deliberately separate from model history.
     * No arbitrary row, token or character truncation is applied here.
     */
    suspend fun fullConversationHistory(): String =
        ConversationHistoryFormatter.format(
            dao.loadConversationHistory().map {
                ChatMessage(it.id, it.role, it.content, it.createdAt, it.source)
            }
        )

    suspend fun add(role: String, content: String, source: String): String {
        val id = UUID.randomUUID().toString()
        dao.insert(
            ChatMessageEntity(
                id = id,
                conversationId = "default",
                role = role,
                content = content,
                createdAt = System.currentTimeMillis(),
                source = source
            )
        )
        return id
    }

    suspend fun updateContent(id: String, content: String) {
        dao.updateContent(id, content)
    }
}

class LocalNoteRepository(private val dao: LocalNoteDao) {
    suspend fun create(content: String): LocalNoteEntity {
        val item = LocalNoteEntity(
            id = UUID.randomUUID().toString(),
            content = content,
            createdAt = System.currentTimeMillis()
        )
        dao.insert(item)
        return item
    }

    suspend fun findById(id: String): LocalNoteEntity? = dao.findById(id)
}
