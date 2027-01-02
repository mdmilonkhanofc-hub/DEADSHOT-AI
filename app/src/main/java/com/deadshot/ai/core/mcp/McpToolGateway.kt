package com.deadshot.ai.core.mcp

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import org.json.JSONObject
import com.deadshot.ai.core.brain.DataSensitivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext


data class McpAvailableTool(
    val serverId: String,
    val name: String,
    val description: String,
    val risk: McpToolRisk,
    val inputSchema: JSONObject
)

/**
 * Stateful host MCP gateway. It loads only owner-approved configurations, keeps
 * remote tool descriptions as untrusted metadata, validates every argument
 * against the discovered schema and applies host-configured risk before a call.
 */
class McpToolGateway(
    private val registry: McpServerRegistry,
    private val secretProvider: McpSecretProvider,
    private val auditSink: McpAuditSink
) {
    private suspend fun recordAudit(
        serverId: String,
        outcome: McpAuditOutcome,
        toolName: String? = null,
        risk: McpToolRisk? = null,
        payloadSha256: String? = null
    ) {
        auditSink.record(
            McpAuditEvent(
                serverId = serverId,
                toolName = toolName,
                outcome = outcome,
                risk = risk,
                payloadSha256 = payloadSha256
            )
        )
    }

    private data class Runtime(
        val client: McpStreamableHttpClient,
        val toolsByName: Map<String, McpToolDescriptor>
    )

    private val runtimes = ConcurrentHashMap<String, Runtime>()

    private companion object {
        const val MAX_DISCOVERED_TOOLS = 128
        const val MAX_TOOL_DESCRIPTION_CHARS = 2_000
    }

    suspend fun connect(serverId: String): List<McpAvailableTool> {
        val configuration = requireNotNull(registry.get(serverId)) {
            "The MCP server is not configured in the owner's encrypted allowlist."
        }
        require(configuration.enabled) { "The MCP server is disabled." }
        runtimes[serverId]?.let { runtime ->
            return listAvailable(configuration, runtime)
        }

        val client = McpStreamableHttpClient(configuration, secretProvider)
        try {
            client.initialize()
            val descriptors = client.listTools()
                .filter { it.name in configuration.approvedToolIds }
                .associateBy { it.name }
            require(descriptors.isNotEmpty()) {
                "The connected MCP server exposes no tools from the owner's approved allowlist."
            }
            val runtime = Runtime(client, descriptors)
            val previous = runtimes.putIfAbsent(serverId, runtime)
            if (previous != null) {
                try {
                    client.closeSession()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // A duplicate-session cleanup failure must not hide the active runtime.
                }
                return listAvailable(configuration, previous)
            }
            recordAudit(serverId, McpAuditOutcome.CONNECTED)
            val available = listAvailable(configuration, runtime)
            return available
        } catch (failure: Exception) {
            try {
                client.closeSession()
            } catch (cancelled: CancellationException) {
                if (failure !is CancellationException) throw cancelled
            } catch (_: Exception) {
                // Preserve the original connection failure; cleanup is best-effort.
            }
            withContext(NonCancellable) {
                runCatching { recordAudit(serverId, McpAuditOutcome.CONNECTION_FAILED) }
                    .onFailure(failure::addSuppressed)
            }
            throw failure
        }
    }

    /**
     * Performs a one-shot authenticated tool discovery for a newly connected app.
     * The discovered tools are returned for host-side allowlist persistence; this
     * temporary client is never registered as an executable runtime.
     */
    suspend fun discoverTools(serverId: String): List<McpAvailableTool> {
        val configuration = requireNotNull(registry.get(serverId)) {
            "The app connection is not staged in the encrypted registry."
        }
        require(configuration.enabled) { "The app connection is disabled." }
        val client = McpStreamableHttpClient(configuration, secretProvider)
        try {
            client.initialize()
            val descriptors = client.listTools()
            require(descriptors.isNotEmpty() && descriptors.size <= MAX_DISCOVERED_TOOLS) {
                "The app returned no tools or exceeded the supported discovery limit."
            }
            val names = descriptors.map { it.name }
            require(names.distinct().size == names.size) {
                "The app returned duplicate tool names; automatic connection was rejected."
            }
            return descriptors.map { descriptor ->
                require(descriptor.name.matches(Regex("[A-Za-z0-9_.:-]{1,128}"))) {
                    "The app returned an invalid tool identifier."
                }
                McpAvailableTool(
                    serverId = serverId,
                    name = descriptor.name,
                    description = descriptor.description.take(MAX_TOOL_DESCRIPTION_CHARS),
                    // Unknown remote tools fail closed. Each invocation requires an
                    // exact owner approval until the host has a trusted risk policy.
                    risk = McpToolRisk.HIGH_RISK,
                    inputSchema = descriptor.inputSchema
                )
            }
        } finally {
            withContext(NonCancellable) {
                runCatching { client.closeSession() }
            }
        }
    }

    /** Returns the exact configured HTTPS host for task-scoped worker egress validation. */
    fun endpointOrigin(serverId: String): String {
        val configuration = requireNotNull(registry.get(serverId)) { "MCP server is not approved." }
        require(configuration.enabled) { "MCP server is disabled." }
        val uri = java.net.URI(configuration.endpoint)
        require(uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()) {
            "MCP endpoint is not a valid approved HTTPS origin."
        }
        return uri.host.lowercase()
    }

    fun availableTools(): List<McpAvailableTool> =
        runtimes.entries.flatMap { (serverId, runtime) ->
            val configuration = registry.get(serverId) ?: return@flatMap emptyList()
            if (!configuration.enabled) return@flatMap emptyList()
            listAvailable(configuration, runtime)
        }.sortedWith(compareBy<McpAvailableTool> { it.serverId }.thenBy { it.name })

    fun requiresOwnerApproval(serverId: String, toolName: String): Boolean {
        val configuration = registry.get(serverId) ?: return true
        if (!configuration.enabled) return true
        return runCatching { configuration.requiresOwnerApproval(toolName) }.getOrDefault(true)
    }

    fun riskOf(serverId: String, toolName: String): McpToolRisk =
        requireNotNull(registry.get(serverId)) { "MCP server is not approved." }.riskOf(toolName)

    suspend fun callTool(
        serverId: String,
        toolName: String,
        arguments: JSONObject,
        ownerApproved: Boolean,
        sensitivity: DataSensitivity = DataSensitivity.PERSONAL
    ): McpToolResult {
        val safeToolName = toolName.takeIf { it.matches(Regex("[A-Za-z0-9_.:-]{1,128}")) }
        val payloadDigest = runCatching { McpActionPayloadHasher.sha256(serverId, toolName, arguments) }.getOrNull()
        var risk: McpToolRisk? = null
        var started = false
        var remoteReturnedSuccessfully = false
        try {
            val configuration = requireNotNull(registry.get(serverId)) {
                "MCP server is not configured in the owner's approved allowlist."
            }
            require(configuration.enabled) { "The MCP server is disabled." }
            require(toolName in configuration.approvedToolIds) {
                "The requested MCP tool is not owner-approved."
            }
            when (sensitivity) {
                DataSensitivity.PUBLIC -> Unit
                DataSensitivity.PERSONAL -> require(configuration.allowPersonalData) {
                    "Personal data sharing is disabled for this MCP server. Enable the explicit owner consent setting before routing personal context."
                }
                DataSensitivity.CONFIDENTIAL -> throw SecurityException(
                    "Confidential data is blocked from remote MCP servers."
                )
            }
            risk = configuration.riskOf(toolName)
            if (risk == McpToolRisk.HIGH_RISK) {
                require(ownerApproved) {
                    "This high-risk MCP tool requires the top-level workflow's exact owner approval before execution."
                }
            }
            val runtime = runtimes[serverId]
                ?: throw IllegalStateException("MCP handshake has not completed. Connect the server first.")
            val descriptor = runtime.toolsByName[toolName]
                ?: throw IllegalArgumentException("The requested tool was not discovered in the connected MCP server.")
            McpToolSchemaValidator.validate(descriptor.inputSchema, arguments)

            val now = System.currentTimeMillis()
            val approval = if (risk == McpToolRisk.HIGH_RISK) {
                McpToolActionApproval(
                    serverId = serverId,
                    toolName = toolName,
                    payloadSha256 = requireNotNull(payloadDigest),
                    approvedAtEpochMillis = now,
                    expiresAtEpochMillis = now + OWNER_APPROVAL_TTL_MS,
                    ownerConfirmed = ownerApproved
                )
            } else null

            // Audit persistence is a mandatory precondition for remote side effects.
            if (payloadDigest == null) throw SecurityException("MCP payload digest could not be calculated.")
            recordAudit(serverId, McpAuditOutcome.TOOL_STARTED, safeToolName, risk, payloadDigest)
            started = true

            val result = runtime.client.callTool(toolName, arguments, approval)
            require(!result.isError) {
                "The MCP server reported a tool error. Its output is untrusted and no success is claimed."
            }
            remoteReturnedSuccessfully = true
            recordAudit(serverId, McpAuditOutcome.TOOL_SUCCEEDED, safeToolName, risk, payloadDigest)
            return result
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                runCatching {
                    recordAudit(
                        serverId,
                        if (started) McpAuditOutcome.TOOL_FAILED else McpAuditOutcome.TOOL_DENIED,
                        safeToolName,
                        risk,
                        payloadDigest
                    )
                }.onFailure(cancelled::addSuppressed)
            }
            throw cancelled
        } catch (failure: Exception) {
            withContext(NonCancellable) {
                runCatching {
                    recordAudit(
                        serverId,
                        when {
                            remoteReturnedSuccessfully -> McpAuditOutcome.TOOL_AUDIT_FAILED
                            started -> McpAuditOutcome.TOOL_FAILED
                            else -> McpAuditOutcome.TOOL_DENIED
                        },
                        safeToolName,
                        risk,
                        payloadDigest
                    )
                }.onFailure(failure::addSuppressed)
            }
            throw failure
        }
    }

    suspend fun disconnect(serverId: String) {
        val runtime = runtimes.remove(serverId) ?: return
        try {
            runtime.client.closeSession()
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                runCatching { recordAudit(serverId, McpAuditOutcome.DISCONNECTED) }
                    .onFailure(cancelled::addSuppressed)
            }
            throw cancelled
        } catch (_: Exception) {
            // The runtime is already detached; a transport close error is non-fatal.
        }
        recordAudit(serverId, McpAuditOutcome.DISCONNECTED)
    }

    suspend fun disconnectAll() {
        val ids = runtimes.keys.toList()
        ids.forEach { disconnect(it) }
    }

    suspend fun removeServer(serverId: String): Boolean {
        disconnect(serverId)
        return registry.remove(serverId)
    }

    private fun listAvailable(
        configuration: McpServerConfiguration,
        runtime: Runtime
    ): List<McpAvailableTool> = runtime.toolsByName.values.mapNotNull { tool ->
        if (tool.name !in configuration.approvedToolIds) return@mapNotNull null
        McpAvailableTool(
            serverId = configuration.serverId,
            name = tool.name,
            description = tool.description,
            risk = configuration.riskOf(tool.name),
            inputSchema = tool.inputSchema
        )
    }

    private fun payloadHash(serverId: String, toolName: String, arguments: JSONObject): String =
        McpActionPayloadHasher.sha256(serverId, toolName, arguments)

    private companion object {
        const val OWNER_APPROVAL_TTL_MS = 5L * 60L * 1000L
    }
}
