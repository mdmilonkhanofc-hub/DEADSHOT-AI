package com.deadshot.ai.core.plugins

import com.deadshot.ai.core.brain.DataSensitivity
import com.deadshot.ai.core.github.GitHubRestClient
import com.deadshot.ai.core.mcp.McpAvailableTool
import com.deadshot.ai.core.mcp.McpRuntimeMemoryBudget
import com.deadshot.ai.core.mcp.McpToolRisk
import org.json.JSONArray
import org.json.JSONObject

/** Built-in native GitHub REST connector. No marketplace-supplied executable code is loaded. */
object GitHubNativePluginDefinition {
    const val PLUGIN_ID = "native.github"
    const val SERVER_ID = "native-github"
    const val API_HOST = "api.github.com"

    val readTools = setOf(
        "github.verify_identity",
        "github.list_repositories",
        "github.list_branches",
        "github.list_commits",
        "github.list_tree",
        "github.compare_branches",
        "github.read_file",
        "github.list_pull_requests"
    )
    val writeTools = setOf(
        "github.create_branch",
        "github.write_file",
        "github.create_issue",
        "github.create_pull_request"
    )
    val allTools = readTools + writeTools

    val manifest = PluginManifest(
        id = PLUGIN_ID,
        displayName = "GitHub",
        description = "Native GitHub REST integration for repository discovery, branch and file inspection, issues, commits and pull requests.",
        publisher = "GitHub",
        version = "1.0.0",
        category = "developer-tools",
        transport = PluginTransport.NATIVE_GITHUB,
        serverId = SERVER_ID,
        endpointHost = API_HOST,
        toolIds = allTools,
        requiredPermissionIds = setOf(
            "github.read",
            "github.write",
            "github.private_repositories"
        )
    )
}

class GitHubNativePluginCatalogSource : PluginCatalogSource {
    override fun discover(): List<PluginManifest> = listOf(GitHubNativePluginDefinition.manifest)
}

/**
 * Native API adapter reuses GitHubRestClient and its existing vault-backed token
 * provider. It never stores or returns PATs and does not revoke the separate
 * owner-level GitHub connection when this plugin is disabled/uninstalled.
 */
class GitHubNativePluginRuntimeAdapter(
    private val client: GitHubRestClient
) : PluginRuntimeAdapter {
    override suspend fun enable(
        manifest: PluginManifest,
        approvedPermissionIds: Set<String>
    ) {
        require(manifest.transport == PluginTransport.NATIVE_GITHUB)
        require(manifest.id == GitHubNativePluginDefinition.PLUGIN_ID)
        require(approvedPermissionIds.containsAll(manifest.requiredPermissionIds)) {
            "GitHub permissions were not explicitly approved."
        }
        val identity = client.verifyIdentity()
        require(identity.login.isNotBlank()) { "GitHub did not return an authenticated account identity." }
    }

    override suspend fun disable(manifest: PluginManifest) {
        require(manifest.id == GitHubNativePluginDefinition.PLUGIN_ID)
        // The PAT belongs to the separate owner-level GitHub connection. Do not
        // destroy that connection when disabling one Marketplace capability.
    }

    override suspend fun uninstall(manifest: PluginManifest) {
        require(manifest.id == GitHubNativePluginDefinition.PLUGIN_ID)
        // Credential revocation remains an explicit action in GitHub connector settings.
    }

    override fun requiresOwnerApproval(manifest: PluginManifest, toolId: String): Boolean =
        manifest.transport != PluginTransport.NATIVE_GITHUB ||
            manifest.id != GitHubNativePluginDefinition.PLUGIN_ID ||
            toolId !in manifest.toolIds ||
            toolId in GitHubNativePluginDefinition.writeTools

    override fun availableTools(manifest: PluginManifest): List<McpAvailableTool> {
        require(manifest.id == GitHubNativePluginDefinition.PLUGIN_ID)
        return GitHubNativePluginDefinition.allTools
            .intersect(manifest.toolIds)
            .sorted()
            .map { toolId ->
                McpAvailableTool(
                    serverId = manifest.serverId,
                    name = toolId,
                    description = description(toolId),
                    risk = if (toolId in GitHubNativePluginDefinition.writeTools) {
                        McpToolRisk.HIGH_RISK
                    } else {
                        McpToolRisk.READ_ONLY
                    },
                    inputSchema = schema(toolId)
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
        require(manifest.id == GitHubNativePluginDefinition.PLUGIN_ID)
        require(manifest.transport == PluginTransport.NATIVE_GITHUB)
        require(toolId in manifest.toolIds && toolId in GitHubNativePluginDefinition.allTools) {
            "GitHub tool is not declared by the installed native plugin."
        }
        require(arguments.toString().length <= MAX_ARGUMENT_CHARS) {
            "GitHub plugin arguments exceed the mobile request budget."
        }
        if (sensitivity == DataSensitivity.CONFIDENTIAL) {
            throw SecurityException("Confidential data is blocked from the remote GitHub API.")
        }
        if (sensitivity == DataSensitivity.PERSONAL) {
            // Private repositories and account metadata require the separately
            // consented scope recorded in the installed plugin permissions.
            require("github.private_repositories" in manifest.requiredPermissionIds) {
                "Private repository access was not declared by this plugin."
            }
        }
        val approvalRequired = requiresOwnerApproval(manifest, toolId)
        require(!approvalRequired || ownerApproved) {
            "This GitHub repository mutation requires explicit approval of the exact action."
        }

        val owner = arguments.optString("owner").trim()
        val repository = arguments.optString("repository").trim()
        val output = when (toolId) {
            "github.verify_identity" -> {
                val identity = client.verifyIdentity()
                JSONObject()
                    .put("login", identity.login)
                    .put("name", identity.name)
                    .put("profile", identity.htmlUrl)
                    .toString()
            }
            "github.list_repositories" -> {
                val limit = arguments.optInt("limit", 50)
                val items = client.listRepositories(limit)
                JSONArray().apply {
                    items.forEach { item ->
                        put(JSONObject()
                            .put("fullName", item.fullName)
                            .put("defaultBranch", item.defaultBranch)
                            .put("private", item.private)
                            .put("url", item.htmlUrl)
                            .put("description", item.description))
                    }
                }.toString()
            }
            "github.list_branches" -> {
                JSONArray().apply {
                    client.listBranches(required(owner, "owner"), required(repository, "repository"), limit(arguments, 100))
                        .forEach { put(JSONObject().put("name", it.name).put("commitSha", it.commitSha)) }
                }.toString()
            }
            "github.list_commits" -> {
                val branch = required(arguments.optString("branch"), "branch")
                JSONArray().apply {
                    client.listCommits(
                        required(owner, "owner"),
                        required(repository, "repository"),
                        branch,
                        limit(arguments, 30)
                    ).forEach {
                        put(JSONObject().put("sha", it.sha).put("message", it.message).put("url", it.htmlUrl))
                    }
                }.toString()
            }
            "github.list_tree" -> {
                val branch = required(arguments.optString("branch"), "branch")
                JSONArray().apply {
                    client.listRepositoryTree(
                        required(owner, "owner"),
                        required(repository, "repository"),
                        branch,
                        arguments.optInt("limit", 300).coerceIn(1, 500)
                    ).forEach {
                        put(JSONObject().put("path", it.path).put("type", it.type).put("sha", it.sha)
                            .put("sizeBytes", it.sizeBytes))
                    }
                }.toString()
            }
            "github.compare_branches" -> {
                val result = client.compareBranches(
                    required(owner, "owner"),
                    required(repository, "repository"),
                    required(arguments.optString("base"), "base"),
                    required(arguments.optString("head"), "head")
                )
                JSONObject().put("status", result.status)
                    .put("aheadBy", result.aheadBy)
                    .put("behindBy", result.behindBy)
                    .put("files", JSONArray().apply {
                        result.files.forEach { file ->
                            put(JSONObject()
                                .put("filename", file.filename)
                                .put("status", file.status)
                                .put("additions", file.additions)
                                .put("deletions", file.deletions)
                                .put("patch", file.patch?.take(MAX_PATCH_CHARS)))
                        }
                    }).toString()
            }
            "github.read_file" -> {
                val file = client.readFile(
                    required(owner, "owner"),
                    required(repository, "repository"),
                    required(arguments.optString("path"), "path"),
                    arguments.optString("ref").takeIf { it.isNotBlank() && it != "null" }
                )
                JSONObject().put("path", file.path).put("sha", file.sha)
                    .put("url", file.htmlUrl).put("content", file.content).toString()
            }
            "github.create_branch" -> {
                val result = client.createBranch(
                    required(owner, "owner"),
                    required(repository, "repository"),
                    required(arguments.optString("newBranch"), "newBranch"),
                    required(arguments.optString("sourceBranch"), "sourceBranch")
                )
                JSONObject().put("name", result.name).put("commitSha", result.commitSha).toString()
            }
            "github.write_file" -> {
                val mode = required(arguments.optString("mode"), "mode").uppercase()
                val existingSha = when (mode) {
                    "CREATE" -> null
                    "UPDATE" -> required(arguments.optString("fileSha"), "fileSha")
                    else -> throw IllegalArgumentException("GitHub file mode must be CREATE or UPDATE.")
                }
                val result = client.writeFile(
                    required(owner, "owner"),
                    required(repository, "repository"),
                    required(arguments.optString("path"), "path"),
                    required(arguments.optString("content"), "content"),
                    required(arguments.optString("message"), "message"),
                    required(arguments.optString("branch"), "branch"),
                    existingSha
                )
                JSONObject().put("path", result.path).put("commitSha", result.commitSha)
                    .put("url", result.htmlUrl).toString()
            }
            "github.create_issue" -> {
                val result = client.createIssue(
                    required(owner, "owner"),
                    required(repository, "repository"),
                    required(arguments.optString("title"), "title"),
                    arguments.optString("body")
                )
                JSONObject().put("number", result.number).put("title", result.title)
                    .put("url", result.htmlUrl).toString()
            }
            "github.list_pull_requests" -> {
                val state = arguments.optString("state", "open").ifBlank { "open" }
                JSONArray().apply {
                    client.listPullRequests(
                        required(owner, "owner"),
                        required(repository, "repository"),
                        state,
                        limit(arguments, 50)
                    ).forEach {
                        put(JSONObject().put("number", it.number).put("title", it.title).put("url", it.htmlUrl))
                    }
                }.toString()
            }
            "github.create_pull_request" -> {
                val result = client.createPullRequest(
                    required(owner, "owner"),
                    required(repository, "repository"),
                    required(arguments.optString("title"), "title"),
                    arguments.optString("body"),
                    required(arguments.optString("head"), "head"),
                    required(arguments.optString("base"), "base")
                )
                JSONObject().put("number", result.number).put("title", result.title)
                    .put("url", result.htmlUrl).toString()
            }
            else -> throw IllegalArgumentException("Unsupported GitHub native tool.")
        }
        McpRuntimeMemoryBudget.requireCharacters(output.length.toLong(), "GitHub plugin result")
        return PluginInvocationReceipt(
            pluginId = manifest.id,
            serverId = manifest.serverId,
            toolId = toolId,
            content = output.take(MAX_OUTPUT_CHARS),
            untrusted = true,
            completedAtEpochMillis = System.currentTimeMillis()
        )
    }

    private fun schema(toolId: String): JSONObject {
        val properties = JSONObject()
        val required = mutableListOf<String>()
        fun field(name: String, type: String, isRequired: Boolean = false) {
            properties.put(name, JSONObject().put("type", type))
            if (isRequired) required += name
        }
        when (toolId) {
            "github.verify_identity" -> Unit
            "github.list_repositories" -> field("limit", "integer")
            "github.list_branches" -> {
                field("owner", "string", true); field("repository", "string", true); field("limit", "integer")
            }
            "github.list_commits" -> {
                field("owner", "string", true); field("repository", "string", true)
                field("branch", "string", true); field("limit", "integer")
            }
            "github.list_tree" -> {
                field("owner", "string", true); field("repository", "string", true)
                field("branch", "string", true); field("limit", "integer")
            }
            "github.compare_branches" -> {
                field("owner", "string", true); field("repository", "string", true)
                field("base", "string", true); field("head", "string", true)
            }
            "github.read_file" -> {
                field("owner", "string", true); field("repository", "string", true)
                field("path", "string", true); field("ref", "string")
            }
            "github.create_branch" -> {
                field("owner", "string", true); field("repository", "string", true)
                field("newBranch", "string", true); field("sourceBranch", "string", true)
            }
            "github.write_file" -> {
                field("owner", "string", true); field("repository", "string", true)
                field("path", "string", true); field("content", "string", true)
                field("message", "string", true); field("branch", "string", true)
                field("mode", "string", true); field("fileSha", "string")
            }
            "github.create_issue" -> {
                field("owner", "string", true); field("repository", "string", true)
                field("title", "string", true); field("body", "string")
            }
            "github.list_pull_requests" -> {
                field("owner", "string", true); field("repository", "string", true)
                field("state", "string"); field("limit", "integer")
            }
            "github.create_pull_request" -> {
                field("owner", "string", true); field("repository", "string", true)
                field("title", "string", true); field("body", "string")
                field("head", "string", true); field("base", "string", true)
            }
        }
        return JSONObject()
            .put("type", "object")
            .put("properties", properties)
            .put("required", JSONArray(required))
            .put("additionalProperties", false)
    }

    private fun description(toolId: String): String = when (toolId) {
        "github.verify_identity" -> "Verify the connected GitHub account without exposing its token."
        "github.list_repositories" -> "List repositories visible to the connected GitHub account."
        "github.list_branches" -> "List branches and their current commit IDs for a repository."
        "github.list_commits" -> "List recent commits on a selected repository branch."
        "github.list_tree" -> "List bounded repository tree paths for a branch."
        "github.compare_branches" -> "Compare two branch refs and return a bounded file/patch summary."
        "github.read_file" -> "Read a bounded text file from a repository ref."
        "github.create_branch" -> "Create a branch from a selected source branch; owner approval required."
        "github.write_file" -> "Create or update a repository file; exact owner approval required."
        "github.create_issue" -> "Create a GitHub issue; owner approval required."
        "github.list_pull_requests" -> "List pull requests for a repository."
        "github.create_pull_request" -> "Create a pull request; owner approval required."
        else -> "GitHub native operation."
    }

    private fun limit(arguments: JSONObject, default: Int): Int =
        arguments.optInt("limit", default).coerceIn(1, 100)

    private fun required(value: String, field: String): String {
        require(value.isNotBlank() && value.length <= MAX_FIELD_CHARS) {
            "GitHub argument '$field' is missing or invalid."
        }
        return value
    }

    private companion object {
        const val MAX_ARGUMENT_CHARS = 32 * 1024
        const val MAX_OUTPUT_CHARS = 16 * 1024
        const val MAX_PATCH_CHARS = 1_200
        const val MAX_FIELD_CHARS = 1_000
    }
}
