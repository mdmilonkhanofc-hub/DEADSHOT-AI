package com.deadshot.ai.core.skills

import com.deadshot.ai.core.brain.BrainTask
import com.deadshot.ai.core.brain.DataSensitivity
import com.deadshot.ai.core.brain.ModelResponse
import com.deadshot.ai.core.brain.ProviderMode
import com.deadshot.ai.core.workflow.CreatorYouTubeAnalyticsSnapshot
import com.deadshot.ai.core.workflow.CreatorYouTubeCapability
import com.deadshot.ai.core.workflow.CreatorYouTubeChannelActionApproval
import com.deadshot.ai.core.workflow.CreatorYouTubeChannelManager
import com.deadshot.ai.core.workflow.CreatorYouTubeChannelProfile
import com.deadshot.ai.core.workflow.CreatorYouTubeComment
import com.deadshot.ai.core.workflow.CreatorYouTubeMetadata
import com.deadshot.ai.core.workflow.CreatorYouTubePage
import com.deadshot.ai.core.workflow.CreatorYouTubePlaylistSummary
import com.deadshot.ai.core.workflow.CreatorYouTubeVideoSummary
import com.deadshot.ai.core.workflow.CreatorYouTubeVisibility
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeChannelAnalyticsSkillTest {
    @Test
    fun readsLiveMetricsAndKeepsPrivateChannelSynthesisLocal() = runBlocking {
        val api = FakeYouTubeManager(
            capabilities = setOf(
                CreatorYouTubeCapability.READ_CHANNEL,
                CreatorYouTubeCapability.READ_VIDEOS,
                CreatorYouTubeCapability.READ_ANALYTICS
            )
        )
        var localOnly = false
        val skill = YouTubeChannelAnalyticsSkill(
            profile(),
            api
        ) { request ->
            localOnly = request.providerMode == ProviderMode.LOCAL_ONLY &&
                request.sensitivity == DataSensitivity.PERSONAL
            Result.success(ModelResponse("Testable topic hypothesis.", "local-model"))
        }
        val result = skill.execute(
            BrainTask(
                id = "youtube-report-1",
                instruction = "Review my channel performance for the last month.",
                skillId = "youtube_channel_analyst",
                sensitivity = DataSensitivity.PERSONAL
            )
        ).getOrThrow()

        assertTrue(localOnly)
        assertTrue(result.contains("LIVE YOUTUBE API DATA"))
        assertTrue(result.contains("Example Channel"))
        assertTrue(result.contains("Subscribers: 1200"))
        assertTrue(result.contains("Estimated minutes watched: 5400.0"))
        assertTrue(result.contains("Recent videos fetched: 1"))
        assertTrue(result.contains("Testable topic hypothesis."))
        assertTrue(api.analyticsCalls == 1)
    }

    @Test
    fun doesNotInventAnalyticsWhenOptionalScopeIsMissing() = runBlocking {
        val api = FakeYouTubeManager(setOf(CreatorYouTubeCapability.READ_CHANNEL))
        val skill = YouTubeChannelAnalyticsSkill(profile(), api) {
            Result.success(ModelResponse("No analytics were available.", "local-model"))
        }
        val result = skill.execute(
            BrainTask(
                id = "youtube-report-2",
                instruction = "Review my channel.",
                skillId = "youtube_channel_analyst",
                sensitivity = DataSensitivity.PERSONAL
            )
        ).getOrThrow()

        assertTrue(result.contains("Analytics metrics: unavailable"))
        assertTrue(result.contains("No analytics were available."))
        assertTrue(api.analyticsCalls == 0)
        assertTrue(api.videoCalls == 0)
    }

    private fun profile() = ProfessionalSkillProfile(
        id = "youtube_channel_analyst",
        displayName = "YouTube Channel & Analytics Strategist",
        mission = "Analyze authorized channel data.",
        requiredEngines = listOf("youtube-data-api", "youtube-analytics-api"),
        expectedOutputs = listOf("channel report"),
        qualityGates = emptyList(),
        readiness = SkillReadiness.INTEGRATED_NOT_DEVICE_VERIFIED
    )

    private class FakeYouTubeManager(
        private val capabilities: Set<CreatorYouTubeCapability>
    ) : CreatorYouTubeChannelManager {
        var analyticsCalls = 0
        var videoCalls = 0

        override suspend fun grantedCapabilities() = capabilities
        override suspend fun channelProfile() = CreatorYouTubeChannelProfile(
            channelId = "UCexample",
            title = "Example Channel",
            description = "A test channel",
            customUrl = null,
            subscriberCount = 1_200,
            videoCount = 45,
            viewCount = 89_000,
            fetchedAtEpochMillis = 1_700_000_000_000
        )
        override suspend fun listVideos(pageToken: String?, pageSize: Int): CreatorYouTubePage<CreatorYouTubeVideoSummary> {
            videoCalls++
            return CreatorYouTubePage(
                items = listOf(
                    CreatorYouTubeVideoSummary(
                        "video-1", "Recent video", "", CreatorYouTubeVisibility.PUBLIC,
                        "2026-12-20T00:00:00Z", null, 500, 30, 4
                    )
                ),
                nextPageToken = null,
                totalResults = 1
            )
        }
        override suspend fun analytics(startDate: String, endDate: String): CreatorYouTubeAnalyticsSnapshot {
            analyticsCalls++
            return CreatorYouTubeAnalyticsSnapshot(
                views = 500,
                estimatedMinutesWatched = 5_400.0,
                averageViewDurationSeconds = 648.0,
                averageViewPercentage = 54.0,
                subscribersGained = 22,
                subscribersLost = 3,
                fetchedAtEpochMillis = 1_700_000_000_000
            )
        }

        override suspend fun uploadVideo(file: java.io.File, metadata: CreatorYouTubeMetadata, visibility: CreatorYouTubeVisibility, approval: CreatorYouTubeChannelActionApproval): CreatorYouTubeVideoSummary =
            error("Analytics skill must never upload.")
        override suspend fun uploadThumbnail(videoId: String, file: java.io.File, approval: CreatorYouTubeChannelActionApproval) =
            error("Analytics skill must never upload thumbnails.")
        override suspend fun listComments(videoId: String, pageToken: String?, pageSize: Int): CreatorYouTubePage<CreatorYouTubeComment> =
            error("Unexpected comment operation.")
        override suspend fun replyToComment(commentId: String, text: String, approval: CreatorYouTubeChannelActionApproval): String =
            error("Analytics skill must never reply.")
        override suspend fun deleteComment(commentId: String, approval: CreatorYouTubeChannelActionApproval) =
            error("Analytics skill must never delete.")
        override suspend fun holdComment(commentId: String, approval: CreatorYouTubeChannelActionApproval) =
            error("Analytics skill must never moderate.")
        override suspend fun markCommentAsSpam(commentId: String, approval: CreatorYouTubeChannelActionApproval) =
            error("Analytics skill must never moderate.")
        override suspend fun updateVideoMetadata(videoId: String, metadata: CreatorYouTubeMetadata, approval: CreatorYouTubeChannelActionApproval) =
            error("Analytics skill must never edit metadata.")
        override suspend fun changeVideoVisibility(videoId: String, visibility: CreatorYouTubeVisibility, approval: CreatorYouTubeChannelActionApproval) =
            error("Analytics skill must never change visibility.")
        override suspend fun scheduleVideo(videoId: String, publishAtIso8601: String, approval: CreatorYouTubeChannelActionApproval) =
            error("Analytics skill must never schedule.")
        override suspend fun listPlaylists(pageToken: String?, pageSize: Int): CreatorYouTubePage<CreatorYouTubePlaylistSummary> =
            error("Unexpected playlist operation.")
        override suspend fun createPlaylist(title: String, description: String, approval: CreatorYouTubeChannelActionApproval): String =
            error("Analytics skill must never create a playlist.")
        override suspend fun updatePlaylist(playlistId: String, title: String, description: String, visibility: CreatorYouTubeVisibility, approval: CreatorYouTubeChannelActionApproval) =
            error("Analytics skill must never edit a playlist.")
        override suspend fun deletePlaylist(playlistId: String, approval: CreatorYouTubeChannelActionApproval) =
            error("Analytics skill must never delete a playlist.")
        override suspend fun addVideoToPlaylist(playlistId: String, videoId: String, approval: CreatorYouTubeChannelActionApproval) =
            error("Analytics skill must never mutate playlists.")
        override suspend fun removeVideoFromPlaylist(playlistItemId: String, approval: CreatorYouTubeChannelActionApproval) =
            error("Analytics skill must never mutate playlists.")
    }
}
