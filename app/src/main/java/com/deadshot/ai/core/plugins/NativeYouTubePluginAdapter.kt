package com.deadshot.ai.core.plugins

import com.deadshot.ai.core.brain.DataSensitivity
import com.deadshot.ai.core.mcp.McpAvailableTool
import com.deadshot.ai.core.mcp.McpRuntimeMemoryBudget
import com.deadshot.ai.core.mcp.McpToolRisk
import com.deadshot.ai.core.workflow.CreatorYouTubeChannelManager
import com.deadshot.ai.core.workflow.CreatorYouTubeOAuthSession
import com.deadshot.ai.core.workflow.GoogleYouTubeOAuthSession
import org.json.JSONArray
import org.json.JSONObject

/**
 * Built-in YouTube Data API / Analytics API adapter. Marketplace exposure is read-only.
 * Creator upload and channel mutations remain behind Creator's separate payload-bound
 * approval gate and are intentionally not exposed as plugin tools.
 */
object NativeYouTubePluginDefinition {
    const val READ_PLUGIN_ID = "native.youtube"
    const val ANALYTICS_PLUGIN_ID = "native.youtube.analytics"
    const val READ_SERVER_ID = "native-youtube-read"
    const val ANALYTICS_SERVER_ID = "native-youtube-analytics"
    const val DATA_API_HOST = "www.googleapis.com"
    const val ANALYTICS_API_HOST = "youtubeanalytics.googleapis.com"
    const val READ_PERMISSION = "youtube.account.read"
    const val ANALYTICS_PERMISSION = "youtube.analytics.read"

    val readTools = setOf(
        "youtube.channel_profile",
        "youtube.list_videos",
        "youtube.list_comments"
    )
    val analyticsTools = setOf("youtube.analytics")
    val mutationTools = setOf(
        "youtube.upload_video",
        "youtube.upload_thumbnail",
        "youtube.edit_video",
        "youtube.change_visibility",
        "youtube.schedule_video",
        "youtube.reply_comment",
        "youtube.delete_comment",
        "youtube.moderate_comment",
        "youtube.manage_playlist"
    )

    val readManifest = PluginManifest(
        id = READ_PLUGIN_ID,
        displayName = "YouTube Channel",
        description = "Read-only native YouTube Data API integration for channel profile, uploaded videos and comments.",
        publisher = "Google",
        version = "1.0.0",
        category = "creator-tools",
        transport = PluginTransport.NATIVE_YOUTUBE,
        serverId = READ_SERVER_ID,
        endpointHost = DATA_API_HOST,
        toolIds = readTools,
        requiredPermissionIds = setOf(READ_PERMISSION)
    )

    val analyticsManifest = PluginManifest(
        id = ANALYTICS_PLUGIN_ID,
        displayName = "YouTube Analytics",
        description = "Read-only native YouTube Analytics API integration. Requires separate owner approval for analytics data transfer.",
        publisher = "Google",
        version = "1.0.0",
        category = "analytics",
        transport = PluginTransport.NATIVE_YOUTUBE,
        serverId = ANALYTICS_SERVER_ID,
        endpointHost = ANALYTICS_API_HOST,
        toolIds = analyticsTools,
        requiredPermissionIds = setOf(READ_PERMISSION, ANALYTICS_PERMISSION)
    )
}

class NativeYouTubePluginCatalogSource : PluginCatalogSource {
    override fun discover(): List<PluginManifest> = listOf(
        NativeYouTubePluginDefinition.readManifest,
        NativeYouTubePluginDefinition.analyticsManifest
    )
}

/** Uses the pre-existing Google Identity session; credentials are never returned to plugin tools. */
class NativeYouTubePluginRuntimeAdapter(
    private val client: CreatorYouTubeChannelManager,
    private val session: CreatorYouTubeOAuthSession
) : PluginRuntimeAdapter {

    override suspend fun enable(manifest: PluginManifest, approvedPermissionIds: Set<String>) {
        val trusted = registeredManifest(manifest)
        require(approvedPermissionIds == trusted.requiredPermissionIds) {
            "Google/YouTube OAuth scopes require exact owner consent."
        }
        require(session.isConnected()) {
            "Connect the Google/YouTube account in Creator Security settings before enabling this Marketplace plugin."
        }
        val scopes = session.grantedScopes()
        require(GoogleYouTubeOAuthSession.SCOPE_YOUTUBE_READ in scopes) {
            "The read-only YouTube OAuth scope was not granted."
        }
        if (trusted.id == NativeYouTubePluginDefinition.ANALYTICS_PLUGIN_ID) {
            require(GoogleYouTubeOAuthSession.SCOPE_YOUTUBE_ANALYTICS in scopes) {
                "YouTube Analytics access needs a separate Google OAuth consent flow."
            }
        }
        val capabilities = client.grantedCapabilities()
        val requiredCapabilities = if (trusted.id == NativeYouTubePluginDefinition.ANALYTICS_PLUGIN_ID) {
            setOf(
                com.deadshot.ai.core.workflow.CreatorYouTubeCapability.READ_CHANNEL,
                com.deadshot.ai.core.workflow.CreatorYouTubeCapability.READ_ANALYTICS
            )
        } else {
            setOf(
                com.deadshot.ai.core.workflow.CreatorYouTubeCapability.READ_CHANNEL,
                com.deadshot.ai.core.workflow.CreatorYouTubeCapability.READ_VIDEOS,
                com.deadshot.ai.core.workflow.CreatorYouTubeCapability.READ_COMMENTS
            )
        }
        require(capabilities.containsAll(requiredCapabilities)) {
            "The connected YouTube account does not grant the capabilities required by this plugin."
        }
    }

    override suspend fun disable(manifest: PluginManifest) {
        registeredManifest(manifest)
        // Marketplace disable does not disconnect the separate owner-managed Google account.
    }

    override suspend fun uninstall(manifest: PluginManifest) {
        registeredManifest(manifest)
        // OAuth account revocation remains an explicit action in Creator Security settings.
    }

    override fun requiresOwnerApproval(manifest: PluginManifest, toolId: String): Boolean =
        runCatching {
            toolId !in registeredManifest(manifest).toolIds ||
                toolId in NativeYouTubePluginDefinition.mutationTools
        }.getOrDefault(true)

    override fun availableTools(manifest: PluginManifest): List<McpAvailableTool> {
        val trusted = registeredManifest(manifest)
        return trusted.toolIds.sorted().map { toolId ->
            McpAvailableTool(
                serverId = trusted.serverId,
                name = toolId,
                description = description(toolId),
                risk = McpToolRisk.READ_ONLY,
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
        val trusted = registeredManifest(manifest)
        require(toolId in trusted.toolIds && toolId !in NativeYouTubePluginDefinition.mutationTools) {
            "The requested YouTube tool is outside the built-in read-only manifest."
        }
        require(arguments.toString().length <= MAX_ARGUMENT_CHARS) {
            "YouTube tool arguments exceed the supported request budget."
        }
        if (sensitivity == DataSensitivity.CONFIDENTIAL) {
            throw SecurityException("Confidential data cannot be sent to the Google/YouTube API.")
        }
        if (sensitivity == DataSensitivity.PERSONAL) {
            require(NativeYouTubePluginDefinition.READ_PERMISSION in trusted.requiredPermissionIds) {
                "YouTube account-data permission was not declared by this plugin."
            }
        }
        require(!requiresOwnerApproval(trusted, toolId) || ownerApproved) {
            "The requested YouTube operation requires explicit owner approval."
        }
        val output = when (toolId) {
            "youtube.channel_profile" -> {
                val profile = client.channelProfile()
                JSONObject()
                    .put("channelId", profile.channelId)
                    .put("title", profile.title)
                    .put("description", profile.description.take(MAX_TEXT_CHARS))
                    .put("customUrl", profile.customUrl)
                    .put("subscriberCount", profile.subscriberCount)
                    .put("videoCount", profile.videoCount)
                    .put("viewCount", profile.viewCount)
                    .put("fetchedAtEpochMillis", profile.fetchedAtEpochMillis)
            }
            "youtube.list_videos" -> {
                val pageSize = boundedPageSize(arguments, MAX_VIDEO_PAGE_SIZE)
                val page = client.listVideos(
                    arguments.optString("pageToken").takeIf { it.isNotBlank() && it != "null" },
                    pageSize
                )
                JSONObject()
                    .put("items", JSONArray().apply {
                        page.items.take(pageSize).forEach { video ->
                            put(JSONObject()
                                .put("videoId", video.videoId)
                                .put("title", video.title.take(MAX_TITLE_CHARS))
                                .put("description", video.description.take(MAX_TEXT_CHARS))
                                .put("visibility", video.visibility.name)
                                .put("publishedAt", video.publishedAt)
                                .put("scheduledAt", video.scheduledAt)
                                .put("viewCount", video.viewCount)
                                .put("likeCount", video.likeCount)
                                .put("commentCount", video.commentCount))
                        }
                    })
                    .put("nextPageToken", page.nextPageToken)
                    .put("totalResults", page.totalResults)
            }
            "youtube.list_comments" -> {
                val videoId = required(arguments.optString("videoId"), "videoId")
                val pageSize = boundedPageSize(arguments, MAX_COMMENT_PAGE_SIZE)
                val page = client.listComments(
                    videoId,
                    arguments.optString("pageToken").takeIf { it.isNotBlank() && it != "null" },
                    pageSize
                )
                JSONObject()
                    .put("items", JSONArray().apply {
                        page.items.take(pageSize).forEach { comment ->
                            put(JSONObject()
                                .put("commentId", comment.commentId)
                                .put("videoId", comment.videoId)
                                .put("authorDisplayName", comment.authorDisplayName.take(160))
                                .put("text", comment.text.take(MAX_TEXT_CHARS))
                                .put("publishedAt", comment.publishedAt)
                                .put("likeCount", comment.likeCount)
                                .put("replyCount", comment.replyCount)
                                .put("heldForReview", comment.isHeldForReview))
                        }
                    })
                    .put("nextPageToken", page.nextPageToken)
                    .put("totalResults", page.totalResults)
            }
            "youtube.analytics" -> {
                check(trusted.id == NativeYouTubePluginDefinition.ANALYTICS_PLUGIN_ID) {
                    "Analytics are exposed only by the separately approved YouTube Analytics plugin."
                }
                val start = requiredDate(arguments.optString("startDate"), "startDate")
                val end = requiredDate(arguments.optString("endDate"), "endDate")
                require(start <= end) { "Analytics start date must not be after end date." }
                val analytics = client.analytics(start, end)
                JSONObject()
                    .put("views", analytics.views)
                    .put("estimatedMinutesWatched", analytics.estimatedMinutesWatched)
                    .put("averageViewDurationSeconds", analytics.averageViewDurationSeconds)
                    .put("averageViewPercentage", analytics.averageViewPercentage)
                    .put("subscribersGained", analytics.subscribersGained)
                    .put("subscribersLost", analytics.subscribersLost)
                    .put("fetchedAtEpochMillis", analytics.fetchedAtEpochMillis)
            }
            else -> throw UnsupportedOperationException("Unsupported native YouTube tool.")
        }.toString()
        McpRuntimeMemoryBudget.requireCharacters(output.length.toLong(), "YouTube plugin result")
        return PluginInvocationReceipt(
            pluginId = trusted.id,
            serverId = trusted.serverId,
            toolId = toolId,
            content = output,
            untrusted = true,
            completedAtEpochMillis = System.currentTimeMillis()
        )
    }

    private fun registeredManifest(manifest: PluginManifest): PluginManifest {
        require(manifest.transport == PluginTransport.NATIVE_YOUTUBE)
        val registered = when (manifest.id) {
            NativeYouTubePluginDefinition.READ_PLUGIN_ID -> NativeYouTubePluginDefinition.readManifest
            NativeYouTubePluginDefinition.ANALYTICS_PLUGIN_ID -> NativeYouTubePluginDefinition.analyticsManifest
            else -> throw IllegalArgumentException("Native YouTube plugin ID is not registered.")
        }
        require(manifest == registered) {
            "Native YouTube manifest identity, endpoint and permissions are fixed by the built-in adapter."
        }
        return registered
    }

    private fun description(toolId: String): String = when (toolId) {
        "youtube.channel_profile" -> "Read the connected owner's YouTube channel profile and statistics."
        "youtube.list_videos" -> "Read a bounded page of uploaded YouTube videos."
        "youtube.list_comments" -> "Read a bounded page of comments for an owner-selected video."
        "youtube.analytics" -> "Read channel analytics for an owner-selected date range."
        else -> "Read-only YouTube operation."
    }

    private fun schema(toolId: String): JSONObject {
        val properties = JSONObject()
        val required = JSONArray()
        when (toolId) {
            "youtube.list_videos" -> {
                properties.put("pageToken", stringSchema("Opaque nextPageToken returned by YouTube."))
                properties.put("pageSize", integerSchema(1, MAX_VIDEO_PAGE_SIZE))
            }
            "youtube.list_comments" -> {
                properties.put("videoId", stringSchema("Exact video ID from the connected owner's channel."))
                properties.put("pageToken", stringSchema("Opaque nextPageToken returned by YouTube."))
                properties.put("pageSize", integerSchema(1, MAX_COMMENT_PAGE_SIZE))
                required.put("videoId")
            }
            "youtube.analytics" -> {
                properties.put("startDate", JSONObject().put("type", "string").put("format", "date"))
                properties.put("endDate", JSONObject().put("type", "string").put("format", "date"))
                required.put("startDate")
                required.put("endDate")
            }
        }
        return JSONObject()
            .put("type", "object")
            .put("properties", properties)
            .put("required", required)
            .put("additionalProperties", false)
    }

    private fun stringSchema(description: String) =
        JSONObject().put("type", "string").put("description", description)
    private fun integerSchema(minimum: Int, maximum: Int) =
        JSONObject().put("type", "integer").put("minimum", minimum).put("maximum", maximum)

    private fun required(value: String, name: String): String =
        value.trim().also { require(it.isNotBlank() && it.length <= 160) { "$name is required and must be bounded." } }

    private fun boundedPageSize(arguments: JSONObject, maximum: Int): Int =
        arguments.optInt("pageSize", DEFAULT_PAGE_SIZE).coerceIn(1, maximum)

    private fun requiredDate(value: String, name: String): String =
        value.trim().also { require(it.matches(Regex("\\d{4}-\\d{2}-\\d{2}"))) { "$name must use YYYY-MM-DD." } }

    private companion object {
        const val DEFAULT_PAGE_SIZE = 25
        const val MAX_VIDEO_PAGE_SIZE = 50
        const val MAX_COMMENT_PAGE_SIZE = 100
        const val MAX_ARGUMENT_CHARS = 8 * 1024
        const val MAX_TEXT_CHARS = 4_000
        const val MAX_TITLE_CHARS = 240
    }
}
