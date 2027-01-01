package com.deadshot.ai.core.mcp

import android.content.Context
import android.util.AtomicFile
import com.deadshot.ai.core.workflow.AndroidKeystoreCreatorProjectDataProtector
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * Schema 1 always wrote allowPersonalData=true without an owner-facing consent control.
 * That legacy value is not an explicit opt-in; require a fresh choice on schema 2+.
 */
internal object McpConfigurationCompatibility {
    fun personalDataConsent(schemaVersion: Int, storedValue: Boolean): Boolean {
        require(schemaVersion in 1..2) { "Unsupported MCP configuration schema version." }
        return schemaVersion >= 2 && storedValue
    }
}

/**
 * Encrypted, atomic persistence for MCP server metadata and owner risk scopes.
 * Bearer credentials are deliberately not stored here; they remain in ApiKeyVault.
 */
class EncryptedMcpServerConfigurationStore(
    context: Context,
    private val protector: com.deadshot.ai.core.workflow.CreatorProjectDataProtector =
        AndroidKeystoreCreatorProjectDataProtector("deadshot.mcp.server-config.aes.v1")
) : McpServerConfigurationPersistence {
    private val root = File(context.applicationContext.filesDir, "secure").apply {
        check(exists() || mkdirs()) { "Could not create the private MCP configuration directory." }
    }
    private val file = AtomicFile(File(root, "mcp-servers.v1"))

    override fun load(): List<McpServerConfiguration> = synchronized(STORE_LOCK) {
        val backup = File(file.baseFile.path + ".bak")
        if (!file.baseFile.exists() && !backup.exists()) return emptyList()
        val storedLength = if (backup.exists()) backup.length() else file.baseFile.length()
        require(storedLength >= MIN_ENCRYPTED_STORE_BYTES &&
            storedLength <= McpRuntimeMemoryBudget.maximumBufferedBytes()) {
            "Encrypted MCP configuration exceeds current Android memory headroom."
        }
        val encrypted = file.openRead().use { it.readBytes() }
        require(encrypted.size >= MIN_ENCRYPTED_STORE_BYTES &&
            encrypted.size.toLong() <= McpRuntimeMemoryBudget.maximumBufferedBytes()) {
            "Encrypted MCP configuration exceeds current Android memory headroom."
        }
        val plaintext = try {
            protector.decrypt(encrypted)
        } finally {
            encrypted.fill(0)
        }
        try {
            McpRuntimeMemoryBudget.requireBytes(plaintext.size.toLong(), "Decrypted MCP configuration")
            val root = JSONObject(String(plaintext, Charsets.UTF_8))
            val schemaVersion = root.optInt("schemaVersion", -1)
            require(schemaVersion in 1..SCHEMA_VERSION) {
                "MCP server configuration schema is unsupported."
            }
            val rows = root.optJSONArray("servers") ?: JSONArray()
            val result = mutableListOf<McpServerConfiguration>()
            for (index in 0 until rows.length()) {
                val item = rows.optJSONObject(index) ?: error("MCP server entry is invalid.")
                val configuration = McpServerConfiguration(
                    serverId = item.getString("serverId"),
                    endpoint = item.getString("endpoint"),
                    approvedToolIds = stringSet(item.optJSONArray("approvedToolIds")),
                    ownerApprovedAtEpochMs = item.getLong("ownerApprovedAtEpochMs"),
                    enabled = item.optBoolean("enabled", false),
                    readOnlyToolIds = stringSet(item.optJSONArray("readOnlyToolIds")),
                    lowRiskToolIds = stringSet(item.optJSONArray("lowRiskToolIds")),
                    allowPersonalData = McpConfigurationCompatibility.personalDataConsent(
                        schemaVersion = schemaVersion,
                        storedValue = item.optBoolean("allowPersonalData", false)
                    )
                )
                require(result.none { it.serverId == configuration.serverId }) {
                    "Duplicate MCP server ID in the encrypted configuration."
                }
                result += configuration
            }
            return result
        } finally {
            plaintext.fill(0)
        }
    }

    override fun save(configurations: List<McpServerConfiguration>) = synchronized(STORE_LOCK) {
        // Refuse to replace an existing encrypted record if its Keystore key or authentication is broken.
        val backup = File(file.baseFile.path + ".bak")
        if (file.baseFile.exists() || backup.exists()) {
            val storedLength = if (file.baseFile.exists()) file.baseFile.length() else backup.length()
            require(storedLength >= MIN_ENCRYPTED_STORE_BYTES &&
                storedLength <= McpRuntimeMemoryBudget.maximumBufferedBytes()) {
                "Existing encrypted MCP configuration exceeds current Android memory headroom."
            }
            val existing = file.openRead().use { it.readBytes() }
            try {
                protector.decrypt(existing).fill(0)
            } finally {
                existing.fill(0)
            }
        }
        require(configurations.map { it.serverId }.distinct().size == configurations.size) {
            "MCP server IDs must be unique."
        }
        val rows = JSONArray()
        configurations.forEach { configuration ->
            rows.put(
                JSONObject()
                    .put("serverId", configuration.serverId)
                    .put("endpoint", configuration.endpoint)
                    .put("approvedToolIds", jsonArray(configuration.approvedToolIds))
                    .put("readOnlyToolIds", jsonArray(configuration.readOnlyToolIds))
                    .put("lowRiskToolIds", jsonArray(configuration.lowRiskToolIds))
                    .put("ownerApprovedAtEpochMs", configuration.ownerApprovedAtEpochMs)
                    .put("enabled", configuration.enabled)
                    .put("allowPersonalData", configuration.allowPersonalData)
            )
        }
        val plaintext = JSONObject()
            .put("schemaVersion", SCHEMA_VERSION)
            .put("servers", rows)
            .toString()
            .toByteArray(Charsets.UTF_8)
        McpRuntimeMemoryBudget.requireBytes(plaintext.size.toLong(), "MCP configuration")
        val encrypted = try {
            protector.encrypt(plaintext)
        } finally {
            plaintext.fill(0)
        }
        var output: java.io.FileOutputStream? = null
        try {
            val stream = file.startWrite()
            output = stream
            stream.write(encrypted)
            stream.fd.sync()
            require(stream.channel.size() <= McpRuntimeMemoryBudget.maximumBufferedBytes()) {
                "Encrypted MCP configuration exceeds current Android memory headroom."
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

    private fun stringSet(array: JSONArray?): Set<String> {
        if (array == null) return emptySet()
        return (0 until array.length()).map { index ->
            require(array.opt(index) is String) { "MCP tool ID must be a string." }
            array.getString(index)
        }.toSet()
    }

    private fun jsonArray(values: Set<String>): JSONArray {
        return JSONArray().also { array -> values.sorted().forEach(array::put) }
    }

    private companion object {
        // AtomicFile wrappers are instance-local; serialize all wrappers for this path.
        val STORE_LOCK = Any()
        const val SCHEMA_VERSION = 2
        const val MIN_ENCRYPTED_STORE_BYTES = 30
    }
}
