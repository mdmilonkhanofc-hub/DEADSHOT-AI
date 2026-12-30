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

@Dao
interface ChatMessageDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: ChatMessageEntity)

    @Query("SELECT * FROM chat_messages ORDER BY createdAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<ChatMessageEntity>>

    /** Full chronological conversation history for model context; no fixed row-count cap. */
    @Query("SELECT * FROM chat_messages WHERE conversationId = 'default' ORDER BY createdAt ASC")
    suspend fun loadConversationHistory(): List<ChatMessageEntity>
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
    entities = [ChatMessageEntity::class, LocalNoteEntity::class, TaskReceiptEntity::class],
    version = 1,
    exportSchema = true
)
abstract class DeadshotDatabase : RoomDatabase() {
    abstract fun messages(): ChatMessageDao
    abstract fun notes(): LocalNoteDao
    abstract fun receipts(): TaskReceiptDao
}

data class ChatMessage(
    val id: String,
    val role: String,
    val content: String,
    val createdAt: Long,
    val source: String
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
        dao.observeRecent(limit).map { rows ->
            rows.asReversed().map {
                ChatMessage(it.id, it.role, it.content, it.createdAt, it.source)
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

    suspend fun add(role: String, content: String, source: String) {
        dao.insert(
            ChatMessageEntity(
                id = UUID.randomUUID().toString(),
                conversationId = "default",
                role = role,
                content = content,
                createdAt = System.currentTimeMillis(),
                source = source
            )
        )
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
