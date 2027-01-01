package com.deadshot.ai.core.mcp

import android.content.Context
import android.util.AtomicFile
import com.deadshot.ai.core.workflow.AndroidKeystoreCreatorProjectDataProtector
import com.deadshot.ai.core.workflow.CreatorProjectDataProtector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

enum class McpAuditOutcome {
    CONNECTED,
    CONNECTION_FAILED,
    TOOL_STARTED,
    TOOL_SUCCEEDED,
    TOOL_FAILED,
    TOOL_DENIED,
    TOOL_AUDIT_FAILED,
    TOKEN_REVOKED,
    TOKEN_REVOCATION_UNAVAILABLE,
    DISCONNECTED
}

/**
 * Deliberately excludes tokens, request arguments, tool output, prompts and failure messages.
 * The payload digest binds an event to the exact approved arguments without persisting them.
 */
data class McpAuditEvent(
    val eventId: String = UUID.randomUUID().toString(),
    val occurredAtEpochMillis: Long = System.currentTimeMillis(),
    val serverId: String,
    val toolName: String?,
    val outcome: McpAuditOutcome,
    val risk: McpToolRisk? = null,
    val payloadSha256: String? = null
) {
    init {
        require(eventId.length in 16..80)
        require(occurredAtEpochMillis > 0L)
        require(serverId.matches(Regex("[A-Za-z0-9._-]{3,80}")))
        require(toolName == null || toolName.matches(Regex("[A-Za-z0-9_.:-]{1,128}")))
        require(payloadSha256 == null || payloadSha256.matches(Regex("[0-9a-fA-F]{64}")))
    }
}

fun interface McpAuditSink {
    suspend fun record(event: McpAuditEvent)
}

/** Encrypted, bounded, append-only audit history. No plaintext fallback is allowed. */
class EncryptedMcpAuditStore(
    context: Context,
    private val protector: CreatorProjectDataProtector =
        AndroidKeystoreCreatorProjectDataProtector("deadshot.mcp.audit.aes.v1")
) : McpAuditSink {
    private val root = File(context.applicationContext.filesDir, "secure").apply {
        check(exists() || mkdirs()) { "Could not create the private MCP audit directory." }
    }
    private val file = AtomicFile(File(root, "mcp-audit.v1"))

    override suspend fun record(event: McpAuditEvent) = withContext(Dispatchers.IO) {
        synchronized(STORE_LOCK) {
            val events = readUnsafe().toMutableList()
            require(events.none { it.eventId == event.eventId }) {
                "Duplicate MCP audit event ID."
            }
            events += event
            writeUnsafe(events.takeLast(MAX_EVENTS))
        }
    }

    suspend fun recent(limit: Int = 100): List<McpAuditEvent> = withContext(Dispatchers.IO) {
        require(limit in 1..MAX_EVENTS)
        synchronized(STORE_LOCK) { readUnsafe().takeLast(limit) }
    }

    private fun readUnsafe(): List<McpAuditEvent> {
        val backup = File(file.baseFile.path + ".bak")
        if (!file.baseFile.exists() && !backup.exists()) return emptyList()
        val encrypted = file.openRead().use { it.readBytes() }
        require(encrypted.size in MIN_ENCRYPTED_BYTES..MAX_ENCRYPTED_BYTES) {
            "Encrypted MCP audit history is invalid or exceeds the storage budget."
        }
        val plaintext = try {
            protector.decrypt(encrypted)
        } finally {
            encrypted.fill(0)
        }
        try {
            require(plaintext.size <= MAX_PLAINTEXT_BYTES) {
                "Decrypted MCP audit history exceeds its memory budget."
            }
            val root = JSONObject(String(plaintext, Charsets.UTF_8))
            require(root.optInt("schemaVersion", -1) == SCHEMA_VERSION) {
                "MCP audit history schema is unsupported."
            }
            val rows = root.optJSONArray("events") ?: JSONArray()
            require(rows.length() <= MAX_EVENTS) { "MCP audit history exceeds its event budget." }
            return (0 until rows.length()).map { index ->
                val row = requireNotNull(rows.optJSONObject(index)) {
                    "MCP audit event is malformed."
                }
                McpAuditEvent(
                    eventId = row.getString("eventId"),
                    occurredAtEpochMillis = row.getLong("occurredAtEpochMillis"),
                    serverId = row.getString("serverId"),
                    toolName = row.optString("toolName").takeIf { it.isNotBlank() },
                    outcome = McpAuditOutcome.valueOf(row.getString("outcome")),
                    risk = row.optString("risk").takeIf { it.isNotBlank() }?.let(McpToolRisk::valueOf),
                    payloadSha256 = row.optString("payloadSha256").takeIf { it.isNotBlank() }
                )
            }
        } finally {
            plaintext.fill(0)
        }
    }

    private fun writeUnsafe(events: List<McpAuditEvent>) {
        val rows = JSONArray()
        events.forEach { event ->
            rows.put(
                JSONObject()
                    .put("eventId", event.eventId)
                    .put("occurredAtEpochMillis", event.occurredAtEpochMillis)
                    .put("serverId", event.serverId)
                    .put("toolName", event.toolName ?: "")
                    .put("outcome", event.outcome.name)
                    .put("risk", event.risk?.name ?: "")
                    .put("payloadSha256", event.payloadSha256 ?: "")
            )
        }
        val plaintext = JSONObject()
            .put("schemaVersion", SCHEMA_VERSION)
            .put("events", rows)
            .toString()
            .toByteArray(Charsets.UTF_8)
        require(plaintext.size <= MAX_PLAINTEXT_BYTES) {
            "MCP audit history exceeds its plaintext memory budget."
        }
        val encrypted = try {
            protector.encrypt(plaintext)
        } finally {
            plaintext.fill(0)
        }
        var output: FileOutputStream? = null
        try {
            val stream = file.startWrite()
            output = stream
            stream.write(encrypted)
            stream.fd.sync()
            require(stream.channel.size() in MIN_ENCRYPTED_BYTES.toLong()..MAX_ENCRYPTED_BYTES.toLong()) {
                "Encrypted MCP audit history exceeds its storage budget."
            }
            file.finishWrite(stream)
            output = null
        } catch (failure: Exception) {
            output?.let(file::failWrite)
            throw failure
        } finally {
            encrypted.fill(0)
        }
    }

    private companion object {
        val STORE_LOCK = Any()
        const val SCHEMA_VERSION = 1
        const val MAX_EVENTS = 512
        const val MIN_ENCRYPTED_BYTES = 30
        const val MAX_PLAINTEXT_BYTES = 512 * 1024
        const val MAX_ENCRYPTED_BYTES = 640 * 1024
    }
}
