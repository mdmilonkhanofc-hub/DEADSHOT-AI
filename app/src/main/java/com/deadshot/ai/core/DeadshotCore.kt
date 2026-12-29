package com.deadshot.ai.core

import androidx.room.*
import com.deadshot.ai.core.network.ConnectivityState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

@Entity(tableName = "chat_messages", indices = [Index(value = ["createdAt"])])
data class ChatMessageEntity(
    @PrimaryKey val id: String, val conversationId: String, val role: String,
    val content: String, val createdAt: Long, val source: String
)
@Entity(tableName = "local_notes", indices = [Index(value = ["createdAt"])])
data class LocalNoteEntity(@PrimaryKey val id: String, val content: String, val createdAt: Long)
@Entity(tableName = "execution_receipts")
data class TaskReceiptEntity(
    @PrimaryKey val taskId: String, val capabilityId: String,
    val status: String, val evidence: String, val createdAt: Long
)

@Dao interface ChatMessageDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insert(item: ChatMessageEntity)
    @Query("SELECT * FROM chat_messages ORDER BY createdAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<ChatMessageEntity>>
}
@Dao interface LocalNoteDao {
    @Insert suspend fun insert(item: LocalNoteEntity)
    @Query("SELECT * FROM local_notes WHERE id = :id LIMIT 1")
    suspend fun findById(id: String): LocalNoteEntity?
}
@Dao interface TaskReceiptDao {
    @Insert suspend fun insert(item: TaskReceiptEntity)
    @Query("SELECT * FROM execution_receipts WHERE taskId = :id LIMIT 1")
    suspend fun findById(id: String): TaskReceiptEntity?
}

@Database(
    entities = [ChatMessageEntity::class, LocalNoteEntity::class, TaskReceiptEntity::class],
    version = 1, exportSchema = true
)
abstract class DeadshotDatabase : RoomDatabase() {
    abstract fun messages(): ChatMessageDao
    abstract fun notes(): LocalNoteDao
    abstract fun receipts(): TaskReceiptDao
}

data class ChatMessage(
    val id: String, val role: String, val content: String,
    val createdAt: Long, val source: String
)
class ChatRepository(private val dao: ChatMessageDao) {
    fun observeRecent(limit: Int = 250): Flow<List<ChatMessage>> =
        dao.observeRecent(limit).map { rows ->
            rows.asReversed().map { ChatMessage(it.id, it.role, it.content, it.createdAt, it.source) }
        }
    suspend fun add(role: String, content: String, source: String) {
        dao.insert(ChatMessageEntity(
            UUID.randomUUID().toString(), "default", role, content,
            System.currentTimeMillis(), source
        ))
    }
}
class LocalNoteRepository(private val dao: LocalNoteDao) {
    suspend fun create(content: String): LocalNoteEntity {
        val item = LocalNoteEntity(UUID.randomUUID().toString(), content, System.currentTimeMillis())
        dao.insert(item)
        return item
    }
    suspend fun findById(id: String): LocalNoteEntity? = dao.findById(id)
}

enum class OfflineBehavior { FULL_LOCAL, DEGRADED_LOCAL, QUEUE_ONLY, NETWORK_REQUIRED }
enum class RiskLevel { LOW, MEDIUM, HIGH, CRITICAL }
data class CapabilityDescriptor(
    val id: String, val title: String, val offlineBehavior: OfflineBehavior,
    val riskLevel: RiskLevel, val requiresOwnerApproval: Boolean
)
class CapabilityRegistry(descriptors: List<CapabilityDescriptor>) {
    private val entries = descriptors.associateBy { it.id }
    init { require(entries.size == descriptors.size) { "Capability IDs must be unique." } }
    fun find(id: String): CapabilityDescriptor? = entries[id]
    fun all(): List<CapabilityDescriptor> = entries.values.toList()
}
class SentinelPolicyGateway {
    fun allows(item: CapabilityDescriptor): Boolean =
        item.id.isNotBlank() && item.riskLevel == RiskLevel.LOW && !item.requiresOwnerApproval
}

sealed interface LocalCommand {
    data class CreateNote(val content: String?) : LocalCommand
    data object Help : LocalCommand
    data object Unknown : LocalCommand
}
class LocalCommandParser {
    private val prefixes = listOf(
        "নোট তৈরি করো", "নোট তৈরি কর", "নোট লিখে রাখো", "নোট লিখে রাখ",
        "নোট বানাও", "নোট:", "create note", "save note", "note:"
    )
    fun parse(input: String): LocalCommand {
        val value = input.trim()
        if (value.isEmpty()) return LocalCommand.Unknown
        val normalized = value.lowercase()
        if (normalized in setOf("help", "সাহায্য", "কি করতে পারো", "কী করতে পারো")) {
            return LocalCommand.Help
        }
        val prefix = prefixes.firstOrNull { normalized.startsWith(it.lowercase()) }
            ?: return LocalCommand.Unknown
        return LocalCommand.CreateNote(
            value.drop(prefix.length).trim().trimStart(':', '-', '—').trim().ifBlank { null }
        )
    }
}

data class ExecutionReply(val text: String, val verified: Boolean = false, val taskId: String? = null)
class ExecutionController(
    private val parser: LocalCommandParser,
    private val registry: CapabilityRegistry,
    private val policy: SentinelPolicyGateway,
    private val notes: LocalNoteRepository,
    private val receipts: TaskReceiptDao
) {
    suspend fun handle(input: String, network: ConnectivityState): ExecutionReply {
        return when (val command = parser.parse(input)) {
            is LocalCommand.CreateNote -> {
                val content = command.content
                    ?: return ExecutionReply("নোটের লেখাটি দিন। উদাহরণ: “নোট তৈরি করো: কাল বিদ্যুৎ বিল দিতে হবে।”")
                createNote(content)
            }
            LocalCommand.Help -> ExecutionReply(
                "এই foundation build-এ local note command কাজ করে। “নোট তৈরি করো: আগামীকাল বাজার করতে হবে।” বলে পরীক্ষা করুন। Cloud AI, voice ও connector এখনো সক্রিয় নয়।"
            )
            LocalCommand.Unknown -> ExecutionReply(when (network) {
                ConnectivityState.ONLINE_READY ->
                    "ইন্টারনেট আছে, কিন্তু live AI provider adapter এখনো সক্রিয় নয়। Local note command ব্যবহার করতে পারেন।"
                ConnectivityState.ONLINE_DEGRADED ->
                    "Network আছে, কিন্তু internet validation সম্পূর্ণ নয়। Local note command ব্যবহার করতে পারেন।"
                ConnectivityState.OFFLINE_LOCAL ->
                    "ইন্টারনেট নেই। প্রস্তুত local command চলবে; cloud reasoning বা live search চলবে না। Note: “নোট তৈরি করো: ...”"
            })
        }
    }

    private suspend fun createNote(content: String): ExecutionReply {
        val capability = registry.find("notes.create")
            ?: return ExecutionReply("নোট তৈরির capability নিবন্ধিত নেই।")
        if (capability.offlineBehavior != OfflineBehavior.FULL_LOCAL || !policy.allows(capability)) {
            return ExecutionReply("নিরাপত্তা নীতির কারণে নোট তৈরির কাজটি অনুমোদিত হয়নি।")
        }
        val taskId = UUID.randomUUID().toString()
        val saved = notes.create(content)
        val readBack = notes.findById(saved.id)
        val verified = readBack != null && readBack.id == saved.id && readBack.content == content
        receipts.insert(TaskReceiptEntity(
            taskId, capability.id,
            if (verified) "VERIFIED" else "VERIFICATION_FAILED",
            if (verified) "Room read-back matched note ID " + saved.id else "Read-back did not match requested note.",
            System.currentTimeMillis()
        ))
        return if (verified) ExecutionReply(
            "নোটটি ফোনে সংরক্ষণ করেছি এবং database থেকে আবার পড়ে মিলিয়ে দেখেছি:\n\n" + content,
            true, taskId
        ) else ExecutionReply(
            "নোট সংরক্ষণের পর যাচাই মেলেনি। কাজটি সম্পন্ন বলে চিহ্নিত করিনি।", false, taskId
        )
    }
}

enum class MotionState {
    IDLE, THINKING, EXECUTING, AWAITING_APPROVAL, VERIFYING, VERIFIED, FAILED, PAUSED, CANCELLED
}
enum class MotionEventType {
    REQUEST_RECEIVED, ACTION_STARTED, APPROVAL_REQUIRED,
    VERIFICATION_STARTED, VERIFICATION_PASSED, FAILED, PAUSED, RESUMED, CANCELLED, RESET
}
data class MotionEvent(val taskId: String, val sequence: Long, val type: MotionEventType)
object MotionReducer {
    fun reduce(current: MotionState, event: MotionEvent): MotionState = when (event.type) {
        MotionEventType.REQUEST_RECEIVED -> MotionState.THINKING
        MotionEventType.ACTION_STARTED -> MotionState.EXECUTING
        MotionEventType.APPROVAL_REQUIRED -> MotionState.AWAITING_APPROVAL
        MotionEventType.VERIFICATION_STARTED -> MotionState.VERIFYING
        MotionEventType.VERIFICATION_PASSED ->
            if (current == MotionState.VERIFYING) MotionState.VERIFIED else current
        MotionEventType.FAILED -> MotionState.FAILED
        MotionEventType.PAUSED -> MotionState.PAUSED
        MotionEventType.RESUMED -> MotionState.EXECUTING
        MotionEventType.CANCELLED -> MotionState.CANCELLED
        MotionEventType.RESET -> MotionState.IDLE
    }
}
