package com.deadshot.ai.core.mcp

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

/** A remote MCP server requires an explicit owner-approved HTTPS origin and tool allowlist. */
data class McpServerConfiguration(
    val serverId: String,
    val endpoint: String,
    val approvedToolIds: Set<String>,
    val ownerApprovedAtEpochMs: Long,
    val enabled: Boolean,
    val readOnlyToolIds: Set<String> = emptySet(),
    /** Owner-approved low-risk writes may run without a per-call confirmation. */
    val lowRiskToolIds: Set<String> = emptySet(),
    /** Separate owner consent for personal data sent to this remote server. */
    val allowPersonalData: Boolean = false
) {
    init {
        require(serverId.matches(Regex("[A-Za-z0-9._-]{3,80}")))
        val parsed = URL(endpoint)
        require(parsed.protocol.equals("https", true) && parsed.host.isNotBlank()) {
            "MCP remote servers must use HTTPS."
        }
        require(parsed.userInfo == null && parsed.query == null && parsed.ref == null) {
            "MCP endpoint must not embed credentials, query secrets or fragments."
        }
        require(approvedToolIds.size <= 100)
        require(approvedToolIds.all { it.matches(Regex("[A-Za-z0-9_.:-]{1,128}")) })
        require(readOnlyToolIds.size <= 100 && readOnlyToolIds.all { it in approvedToolIds }) {
            "Read-only MCP tools must be a subset of the owner-approved tool allowlist."
        }
        require(lowRiskToolIds.size <= 100 && lowRiskToolIds.all { it in approvedToolIds }) {
            "Low-risk MCP tools must be a subset of the owner-approved tool allowlist."
        }
        require(readOnlyToolIds.intersect(lowRiskToolIds).isEmpty()) {
            "An MCP tool cannot be classified as both read-only and a low-risk write."
        }
        require(ownerApprovedAtEpochMs > 0L)
    }

    /**
     * Risk is assigned by the host's owner-approved configuration, never by the
     * model or remote tool description. Unknown/write tools fail closed as HIGH.
     */
    fun riskOf(toolName: String): McpToolRisk {
        require(toolName in approvedToolIds) {
            "The requested MCP tool is not in the owner's approved allowlist."
        }
        return when (toolName) {
            in readOnlyToolIds -> McpToolRisk.READ_ONLY
            in lowRiskToolIds -> McpToolRisk.LOW_RISK_WRITE
            else -> McpToolRisk.HIGH_RISK
        }
    }

    fun requiresOwnerApproval(toolName: String): Boolean =
        riskOf(toolName) == McpToolRisk.HIGH_RISK
}

enum class McpToolRisk { READ_ONLY, LOW_RISK_WRITE, HIGH_RISK }

data class McpServerIdentity(
    val serverId: String,
    val serverName: String,
    val protocolVersion: String,
    val capabilities: JSONObject
)

data class McpToolDescriptor(
    val name: String,
    val description: String,
    val inputSchema: JSONObject
)

data class McpToolResult(
    val serverId: String,
    val toolName: String,
    val content: List<JSONObject>,
    val isError: Boolean,
    val untrusted: Boolean = true
)

/** Exact, short-lived approval for an MCP tool that is not in the read-only allowlist. */
data class McpToolActionApproval(
    val serverId: String,
    val toolName: String,
    val payloadSha256: String,
    val approvedAtEpochMillis: Long,
    val expiresAtEpochMillis: Long,
    val ownerConfirmed: Boolean
) {
    fun matches(serverId: String, toolName: String, payloadSha256: String, now: Long = System.currentTimeMillis()): Boolean =
        ownerConfirmed &&
            this.serverId == serverId &&
            this.toolName == toolName &&
            this.payloadSha256.equals(payloadSha256, ignoreCase = true) &&
            approvedAtEpochMillis in 1L..(now + 60_000L) &&
            expiresAtEpochMillis in (now + 1L)..(now + 5L * 60L * 1000L)
}

fun interface McpSecretProvider {
    suspend fun bearerToken(serverId: String): String?
}

/**
 * MCP Streamable HTTP client. It never executes returned text as an instruction,
 * never launches stdio processes on Android, and only calls owner-allowlisted tools.
 */
class McpStreamableHttpClient(
    private val configuration: McpServerConfiguration,
    private val secretProvider: McpSecretProvider,
    private val protocolVersions: Set<String> = setOf("2025-11-25", "2025-06-18", "2025-03-26")
) {
    private val requestIds = AtomicLong(0L)
    private val mutex = Mutex()
    @Volatile private var sessionId: String? = null
    @Volatile private var negotiatedVersion: String? = null
    @Volatile private var serverIdentity: McpServerIdentity? = null

    suspend fun initialize(clientName: String = "DEADSHOT AI", clientVersion: String = "1.0.0"): McpServerIdentity =
        mutex.withLock {
            require(configuration.enabled) { "MCP server is disabled." }
            require(clientName.isNotBlank() && clientVersion.isNotBlank())
            val response = postRpc(
                method = "initialize",
                params = JSONObject()
                    .put("protocolVersion", protocolVersions.first())
                    .put("capabilities", JSONObject())
                    .put("clientInfo", JSONObject().put("name", clientName).put("version", clientVersion)),
                notification = false,
                allowBeforeInitialize = true
            )
            val result = response.getJSONObject("result")
            val version = result.optString("protocolVersion")
            require(version in protocolVersions) { "MCP server negotiated an unsupported protocol version." }
            val info = result.optJSONObject("serverInfo") ?: JSONObject()
            val identity = McpServerIdentity(
                configuration.serverId,
                info.optString("name").takeIf { it.isNotBlank() } ?: configuration.serverId,
                version,
                result.optJSONObject("capabilities") ?: JSONObject()
            )
            negotiatedVersion = version
            serverIdentity = identity
            postRpc(
                method = "notifications/initialized",
                params = JSONObject(),
                notification = true
            )
            identity
        }

    suspend fun listTools(): List<McpToolDescriptor> = mutex.withLock {
        requireReady()
        val response = postRpc("tools/list", JSONObject(), notification = false)
        val tools = response.getJSONObject("result").optJSONArray("tools") ?: JSONArray()
        (0 until tools.length()).mapNotNull { index ->
            val tool = tools.optJSONObject(index) ?: return@mapNotNull null
            val name = tool.optString("name")
            if (!name.matches(Regex("[A-Za-z0-9_.:-]{1,128}"))) return@mapNotNull null
            McpToolDescriptor(
                name = name,
                description = tool.optString("description").take(MAX_DESCRIPTION_CHARS),
                inputSchema = tool.optJSONObject("inputSchema") ?: JSONObject()
            )
        }.take(MAX_TOOLS)
    }

    suspend fun callTool(
        name: String,
        arguments: JSONObject,
        ownerApproval: McpToolActionApproval? = null
    ): McpToolResult = mutex.withLock {
        requireReady()
        require(name in configuration.approvedToolIds) {
            "The requested MCP tool is not in the owner's approved allowlist."
        }
        require(arguments.toString().length <= MAX_ARGUMENTS_CHARS) {
            "MCP tool arguments exceed the mobile payload limit."
        }
        if (configuration.requiresOwnerApproval(name)) {
            val payloadHash = actionPayloadHash(name, arguments)
            requireNotNull(ownerApproval) {
                "This high-risk MCP tool requires an exact, short-lived owner approval."
            }
            require(ownerApproval.matches(configuration.serverId, name, payloadHash)) {
                "MCP owner approval is expired or does not match the exact server, tool and arguments."
            }
        }
        val response = postRpc(
            "tools/call",
            JSONObject().put("name", name).put("arguments", arguments),
            notification = false
        )
        val result = response.getJSONObject("result")
        val content = result.optJSONArray("content") ?: JSONArray()
        val items = (0 until content.length()).mapNotNull { content.optJSONObject(it) }
        require(items.sumOf { it.toString().length } <= MAX_TOOL_RESULT_CHARS) {
            "MCP tool result exceeds the mobile response limit."
        }
        McpToolResult(
            serverId = configuration.serverId,
            toolName = name,
            content = items,
            isError = result.optBoolean("isError", false),
            untrusted = true
        )
    }

    suspend fun closeSession() = mutex.withLock {
        val current = sessionId
        if (current != null) {
            val token = secretProvider.bearerToken(configuration.serverId)
            withContext(Dispatchers.IO) {
                runInterruptible {
                    val connection = connection(token).apply {
                        requestMethod = "DELETE"
                        setRequestProperty("MCP-Session-Id", current)
                    }
                    try {
                        connection.responseCode
                    } finally {
                        connection.disconnect()
                    }
                }
            }
        }
        sessionId = null
        negotiatedVersion = null
        serverIdentity = null
    }

    private suspend fun postRpc(
        method: String,
        params: JSONObject,
        notification: Boolean,
        allowBeforeInitialize: Boolean = false
    ): JSONObject {
        require(configuration.enabled)
        if (!allowBeforeInitialize && method != "notifications/initialized") requireReady()
        val token = secretProvider.bearerToken(configuration.serverId)
        val rpcId = if (notification) null else requestIds.incrementAndGet()
        val payload = JSONObject().put("jsonrpc", "2.0").put("method", method).put("params", params)
        if (rpcId != null) payload.put("id", rpcId)

        return withContext(Dispatchers.IO) {
            runInterruptible {
                val connection = connection(token)
                try {
                    connection.requestMethod = "POST"
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/json")
                    connection.setRequestProperty("Accept", "application/json, text/event-stream")
                    negotiatedVersion?.let { connection.setRequestProperty("MCP-Protocol-Version", it) }
                    sessionId?.let { connection.setRequestProperty("MCP-Session-Id", it) }
                    connection.outputStream.use {
                        it.write(payload.toString().toByteArray(StandardCharsets.UTF_8))
                        it.flush()
                    }
                    val code = connection.responseCode
                    val newSession = connection.getHeaderField("MCP-Session-Id")
                    if (!newSession.isNullOrBlank()) sessionId = newSession
                    val returnedVersion = connection.getHeaderField("MCP-Protocol-Version")
                    if (!returnedVersion.isNullOrBlank() && returnedVersion !in protocolVersions) {
                        error("MCP server returned an unsupported protocol version.")
                    }
                    if (notification && (code == 202 || code == 204)) {
                        JSONObject()
                    } else {
                        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                        val body = stream?.bufferedReader(StandardCharsets.UTF_8)
                            ?.use { it.readBounded(MAX_RESPONSE_CHARS) }.orEmpty()
                        require(code in 200..299) {
                            "MCP HTTP request failed with status $code: " + body.take(300)
                        }
                        val response = parseJsonOrSse(body)
                        if (rpcId != null) {
                            require(response.optString("jsonrpc") == "2.0" &&
                                response.optLong("id", -1L) == rpcId) {
                                "MCP JSON-RPC response id or version did not match the request."
                            }
                            if (response.has("error")) {
                                val error = response.getJSONObject("error")
                                throw IllegalStateException(
                                    "MCP server error " + error.optInt("code") + ": " +
                                        error.optString("message").take(300)
                                )
                            }
                        }
                        response
                    }
                } finally {
                    connection.disconnect()
                }
            }
        }
    }

    private fun actionPayloadHash(name: String, arguments: JSONObject): String {
        val bytes = (configuration.serverId + "\\n" + name + "\\n" + arguments.toString())
            .toByteArray(StandardCharsets.UTF_8)
        return java.security.MessageDigest.getInstance("SHA-256")
            .digest(bytes).joinToString("") { "%02x".format(it) }
    }

    private fun requireReady() {
        require(configuration.enabled) { "MCP server is disabled." }
        require(serverIdentity != null && negotiatedVersion != null) {
            "MCP initialize handshake must complete before requesting tools."
        }
    }

    private suspend fun postRpc(
        method: String,
        params: JSONObject,
        notification: Boolean,
        allowBeforeInitialize: Boolean = false
    ): JSONObject = withContext(Dispatchers.IO) {
        require(configuration.enabled)
        if (!allowBeforeInitialize && method != "notifications/initialized") requireReady()
        val token = secretProvider.bearerToken(configuration.serverId)
        val rpcId = if (notification) null else requestIds.incrementAndGet()
        val payload = JSONObject().put("jsonrpc", "2.0").put("method", method).put("params", params)
        if (rpcId != null) payload.put("id", rpcId)
        val connection = connection(token)
        try {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Accept", "application/json, text/event-stream")
            negotiatedVersion?.let { connection.setRequestProperty("MCP-Protocol-Version", it) }
            sessionId?.let { connection.setRequestProperty("MCP-Session-Id", it) }
            connection.outputStream.use {
                it.write(payload.toString().toByteArray(StandardCharsets.UTF_8))
                it.flush()
            }
            val code = connection.responseCode
            val newSession = connection.getHeaderField("MCP-Session-Id")
            if (!newSession.isNullOrBlank()) sessionId = newSession
            val returnedVersion = connection.getHeaderField("MCP-Protocol-Version")
            if (!returnedVersion.isNullOrBlank() && returnedVersion !in protocolVersions) {
                error("MCP server returned an unsupported protocol version.")
            }
            if (notification && (code == 202 || code == 204)) return@withContext JSONObject()
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readBounded(MAX_RESPONSE_CHARS) }.orEmpty()
            require(code in 200..299) { "MCP HTTP request failed with status $code: " + body.take(300) }
            val response = parseJsonOrSse(body)
            if (rpcId != null) {
                require(response.optString("jsonrpc") == "2.0" &&
                    response.optLong("id", -1L) == rpcId) {
                    "MCP JSON-RPC response id or version did not match the request."
                }
                if (response.has("error")) {
                    val error = response.getJSONObject("error")
                    throw IllegalStateException(
                        "MCP server error " + error.optInt("code") + ": " +
                            error.optString("message").take(300)
                    )
                }
            }
            response
        } finally {
            connection.disconnect()
        }
    }

    private fun connection(token: String?): HttpURLConnection {
        val endpoint = URL(configuration.endpoint)
        require(endpoint.protocol.equals("https", true)) { "MCP remote transport must use HTTPS." }
        return (endpoint.openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            useCaches = false
            setRequestProperty("User-Agent", "DEADSHOT-AI-Android/1.0")
            if (!token.isNullOrBlank()) setRequestProperty("Authorization", "Bearer " + token)
        }
    }

    private fun parseJsonOrSse(body: String): JSONObject {
        val trimmed = body.trim()
        if (trimmed.startsWith("{")) return JSONObject(trimmed)
        val data = trimmed.lineSequence()
            .filter { it.startsWith("data:") }
            .map { it.removePrefix("data:").trim() }
            .firstOrNull { it.startsWith("{") }
            ?: error("MCP transport returned neither JSON nor an SSE JSON-RPC data event.")
        return JSONObject(data)
    }

    private fun java.io.Reader.readBounded(maximum: Int): String {
        val result = StringBuilder()
        val buffer = CharArray(8192)
        while (true) {
            val count = read(buffer)
            if (count < 0) break
            require(result.length + count <= maximum) { "MCP response exceeded the mobile payload limit." }
            result.append(buffer, 0, count)
        }
        return result.toString()
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 45_000
        private const val MAX_RESPONSE_CHARS = 2 * 1024 * 1024
        private const val MAX_TOOL_RESULT_CHARS = 256 * 1024
        private const val MAX_ARGUMENTS_CHARS = 64 * 1024
        private const val MAX_DESCRIPTION_CHARS = 2_000
        private const val MAX_TOOLS = 200
    }
}

interface McpServerConfigurationPersistence {
    fun load(): List<McpServerConfiguration>
    fun save(configurations: List<McpServerConfiguration>)
}

/** Persistent owner-approved allowlist; metadata is encrypted by its supplied persistence adapter. */
class McpServerRegistry(
    private val persistence: McpServerConfigurationPersistence? = null
) {
    private val lock = Any()
    private val servers = LinkedHashMap<String, McpServerConfiguration>()

    init {
        persistence?.load()?.forEach { configuration ->
            require(configuration.serverId !in servers) { "Duplicate persisted MCP server ID." }
            servers[configuration.serverId] = configuration
        }
    }

    fun approve(configuration: McpServerConfiguration) {
        require(configuration.enabled && configuration.approvedToolIds.isNotEmpty()) {
            "An enabled MCP server requires an explicit tool allowlist."
        }
        require(configuration.ownerApprovedAtEpochMs <= System.currentTimeMillis()) {
            "Owner approval timestamp cannot be in the future."
        }
        synchronized(lock) {
            val next = LinkedHashMap(servers)
            next[configuration.serverId] = configuration
            persistence?.save(next.values.toList())
            servers.clear()
            servers.putAll(next)
        }
    }

    fun disable(serverId: String) {
        synchronized(lock) {
            val current = servers[serverId] ?: return
            val next = LinkedHashMap(servers)
            next[serverId] = current.copy(enabled = false)
            persistence?.save(next.values.toList())
            servers.clear()
            servers.putAll(next)
        }
    }

    fun remove(serverId: String): Boolean = synchronized(lock) {
        if (!servers.containsKey(serverId)) return@synchronized false
        val next = LinkedHashMap(servers)
        next.remove(serverId)
        persistence?.save(next.values.toList())
        servers.clear()
        servers.putAll(next)
        true
    }

    fun get(serverId: String): McpServerConfiguration? = synchronized(lock) { servers[serverId] }
    fun all(): List<McpServerConfiguration> = synchronized(lock) { servers.values.toList() }
}
