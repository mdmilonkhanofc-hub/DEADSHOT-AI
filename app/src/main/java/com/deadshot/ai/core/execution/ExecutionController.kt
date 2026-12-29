package com.deadshot.ai.core.execution

import com.deadshot.ai.core.brain.LocalCommand
import com.deadshot.ai.core.brain.LocalCommandParser
import com.deadshot.ai.core.capability.CapabilityRegistry
import com.deadshot.ai.core.capability.OfflineBehavior
import com.deadshot.ai.core.capability.SentinelPolicyGateway
import com.deadshot.ai.core.data.LocalNoteRepository
import com.deadshot.ai.core.data.TaskReceiptDao
import com.deadshot.ai.core.data.TaskReceiptEntity
import com.deadshot.ai.core.network.ConnectivityState
import java.util.UUID

data class ExecutionReply(
    val text: String,
    val verified: Boolean = false,
    val taskId: String? = null
)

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
                    ?: return ExecutionReply(
                        "নোটের লেখাটি দিন। উদাহরণ: “নোট তৈরি করো: কাল বিদ্যুৎ বিল দিতে হবে।”"
                    )
                createNote(content)
            }

            LocalCommand.Help -> ExecutionReply(
                "এই foundation build-এ local note command কাজ করে। “নোট তৈরি করো: আগামীকাল বাজার করতে হবে।” বলে পরীক্ষা করুন। Cloud AI, voice ও connector এখনো সক্রিয় নয়।"
            )

            LocalCommand.Unknown -> ExecutionReply(
                when (network) {
                    ConnectivityState.ONLINE_READY ->
                        "ইন্টারনেট আছে, কিন্তু live AI provider adapter এখনো সক্রিয় নয়। Local note command ব্যবহার করতে পারেন।"
                    ConnectivityState.ONLINE_DEGRADED ->
                        "Network আছে, কিন্তু internet validation সম্পূর্ণ নয়। Local note command ব্যবহার করতে পারেন।"
                    ConnectivityState.OFFLINE_LOCAL ->
                        "ইন্টারনেট নেই। প্রস্তুত local command চলবে; cloud reasoning বা live search চলবে না। Note: “নোট তৈরি করো: ...”"
                }
            )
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
        val verified = readBack != null &&
            readBack.id == saved.id &&
            readBack.content == content

        receipts.insert(
            TaskReceiptEntity(
                taskId = taskId,
                capabilityId = capability.id,
                status = if (verified) "VERIFIED" else "VERIFICATION_FAILED",
                evidence = if (verified) {
                    "Room read-back matched note ID " + saved.id
                } else {
                    "Read-back did not match requested note."
                },
                createdAt = System.currentTimeMillis()
            )
        )

        return if (verified) {
            ExecutionReply(
                "নোটটি ফোনে সংরক্ষণ করেছি এবং database থেকে আবার পড়ে মিলিয়ে দেখেছি:\n\n" + content,
                verified = true,
                taskId = taskId
            )
        } else {
            ExecutionReply(
                "নোট সংরক্ষণের পর যাচাই মেলেনি। কাজটি সম্পন্ন বলে চিহ্নিত করিনি।",
                verified = false,
                taskId = taskId
            )
        }
    }
}
