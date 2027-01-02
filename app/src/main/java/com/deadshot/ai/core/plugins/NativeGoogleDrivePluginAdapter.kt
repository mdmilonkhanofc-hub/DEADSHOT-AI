package com.deadshot.ai.core.plugins

import com.deadshot.ai.core.brain.DataSensitivity
import com.deadshot.ai.core.mcp.McpAvailableTool
import com.deadshot.ai.core.mcp.McpRuntimeMemoryBudget
import com.deadshot.ai.core.mcp.McpToolRisk
import com.deadshot.ai.core.workflow.CreatorYouTubeOAuthSession
import com.deadshot.ai.core.workflow.GoogleYouTubeOAuthSession
import org.json.JSONArray
import org.json.JSONObject

object NativeGoogleDrivePluginDefinition {
    const val PLUGIN_ID = "native.google_drive"
    const val SERVER_ID = "native-google-drive"
    const val API_HOST = GoogleDriveApiClient.API_HOST
    const val READ_PERMISSION = GoogleDriveApiClient.READ_SCOPE_PERMISSION
    val tools = setOf("drive.search_files", "drive.get_file_metadata", "drive.read_text_file")

    val manifest = PluginManifest(
        id = PLUGIN_ID,
        displayName = "Google Drive",
        description = "Read-only Google Drive API access for owner-approved file search, metadata and bounded text extraction.",
        publisher = "Google",
        version = "1.0.0",
        category = "storage",
        transport = PluginTransport.NATIVE_GOOGLE_DRIVE,
        serverId = SERVER_ID,
        endpointHost = API_HOST,
        toolIds = tools,
        requiredPermissionIds = setOf(READ_PERMISSION)
    )
}

class NativeGoogleDrivePluginCatalogSource : PluginCatalogSource {
    override fun discover(): List<PluginManifest> = listOf(NativeGoogleDrivePluginDefinition.manifest)
}

class NativeGoogleDrivePluginRuntimeAdapter(
    private val client: GoogleDriveApiClient,
    private val session: CreatorYouTubeOAuthSession
) : PluginRuntimeAdapter {
    override suspend fun enable(manifest: PluginManifest, approvedPermissionIds: Set<String>) {
        val trusted = verifyManifest(manifest)
        require(approvedPermissionIds == trusted.requiredPermissionIds) {
            "Google Drive access requires exact owner consent for the read-only OAuth scope."
        }
        require(
            session.isConnected() &&
                GoogleYouTubeOAuthSession.SCOPE_GOOGLE_DRIVE_READ in session.grantedScopes()
        ) { "Grant Google Drive read-only OAuth consent in DEADSHOT Security before enabling this plugin." }
    }

    override suspend fun disable(manifest: PluginManifest) {
        verifyManifest(manifest)
    }

    override suspend fun uninstall(manifest: PluginManifest) {
        verifyManifest(manifest)
    }

    override fun requiresOwnerApproval(manifest: PluginManifest, toolId: String): Boolean =
        runCatching {
            verifyManifest(manifest)
            toolId in NativeGoogleDrivePluginDefinition.tools
        }.getOrDefault(true)

    override fun availableTools(manifest: PluginManifest): List<McpAvailableTool> {
        val trusted = verifyManifest(manifest)
        return trusted.toolIds.sorted().map { id ->
            McpAvailableTool(
                serverId = trusted.serverId,
                name = id,
                description = when (id) {
                    "drive.search_files" -> "Search the connected owner's Google Drive by filename. Read-only and bounded to 25 results."
                    "drive.get_file_metadata" -> "Read metadata for one exact owner-selected Google Drive file ID."
                    else -> "Read one owner-selected text file or export a Google Doc as bounded plain text."
                },
                risk = McpToolRisk.READ_ONLY,
                inputSchema = schema(id)
            )
        }
    }

    override suspend fun invoke(
        manifest: PluginManifest,
        toolId: String,
        arguments: JSONObject,
        ownerApproved: Boolean,
        sensitivity: DataSensitivity
    ): PluginInvocationReceipt {
        val trusted = verifyManifest(manifest)
        require(toolId in trusted.toolIds) { "The requested operation is outside the native Google Drive allowlist." }
        require(arguments.toString().length in 2..MAX_ARGUMENT_CHARS) { "Google Drive arguments exceed the supported request budget." }
        if (sensitivity == DataSensitivity.CONFIDENTIAL) {
            throw SecurityException("Confidential data cannot be sent to Google Drive API tools.")
        }
        if (sensitivity == DataSensitivity.PERSONAL) {
            check(NativeGoogleDrivePluginDefinition.READ_PERMISSION in trusted.requiredPermissionIds) {
                "Google Drive personal-data access was not declared by this plugin."
            }
        }
        check(ownerApproved) { "Google Drive reads require explicit owner approval of the exact tool invocation." }

        val output = when (toolId) {
            "drive.search_files" -> client.searchFiles(
                query = arguments.getString("query"),
                pageSize = arguments.optInt("pageSize", 20),
                pageToken = arguments.optString("pageToken").takeIf { it.isNotBlank() && it != "null" }
            )
            "drive.get_file_metadata" -> client.fileMetadata(arguments.getString("fileId"))
            "drive.read_text_file" -> client.readTextFile(arguments.getString("fileId"))
            else -> throw IllegalArgumentException("Unknown Google Drive tool.")
        }
        val serialized = output.toString()
        McpRuntimeMemoryBudget.requireCharacters(serialized.length.toLong(), "Google Drive plugin result")
        return PluginInvocationReceipt(
            pluginId = trusted.id,
            serverId = trusted.serverId,
            toolId = toolId,
            content = serialized.take(MAX_RESULT_CHARS),
            untrusted = true,
            completedAtEpochMillis = System.currentTimeMillis()
        )
    }

    private fun verifyManifest(manifest: PluginManifest): PluginManifest {
        manifest.validate()
        require(manifest == NativeGoogleDrivePluginDefinition.manifest) {
            "Native Google Drive identity and capabilities are fixed by source."
        }
        return NativeGoogleDrivePluginDefinition.manifest
    }

    private fun schema(toolId: String): JSONObject {
        val properties = JSONObject()
        val required = JSONArray()
        when (toolId) {
            "drive.search_files" -> {
                properties.put("query", stringSchema("Filename fragment to search in the owner's Google Drive.", 512))
                properties.put("pageSize", JSONObject().put("type", "integer").put("minimum", 1).put("maximum", 25))
                properties.put("pageToken", stringSchema("Opaque nextPageToken returned by a previous search.", 2_048))
                required.put("query")
            }
            "drive.get_file_metadata", "drive.read_text_file" -> {
                properties.put("fileId", stringSchema("Exact Drive file ID from an owner-approved search.", 256))
                required.put("fileId")
            }
        }
        return JSONObject()
            .put("type", "object")
            .put("properties", properties)
            .put("required", required)
            .put("additionalProperties", false)
    }

    private fun stringSchema(description: String, maxLength: Int) = JSONObject()
        .put("type", "string")
        .put("description", description)
        .put("maxLength", maxLength)

    private companion object {
        const val MAX_ARGUMENT_CHARS = 12 * 1024
        const val MAX_RESULT_CHARS = 256 * 1024
    }
}
