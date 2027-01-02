package com.deadshot.ai.core.plugins

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeYouTubePluginAdapterTest {
    @Test
    fun marketplaceSeparatesBasicReadAndAnalyticsConsentScopes() {
        val read = NativeYouTubePluginDefinition.readManifest
        val analytics = NativeYouTubePluginDefinition.analyticsManifest
        read.validate()
        analytics.validate()

        assertEquals(setOf("youtube.account.read"), read.requiredPermissionIds)
        assertEquals(
            setOf("youtube.account.read", "youtube.analytics.read"),
            analytics.requiredPermissionIds
        )
        assertTrue(read.toolIds.containsAll(NativeYouTubePluginDefinition.readTools))
        assertEquals(setOf("youtube.analytics"), analytics.toolIds)
        assertFalse(read.toolIds.contains("youtube.analytics"))
    }

    @Test
    fun builtInYouTubeAdaptersExposeOnlyReadOnlyTools() {
        val read = NativeYouTubePluginDefinition.readManifest
        val analytics = NativeYouTubePluginDefinition.analyticsManifest
        assertTrue(read.toolIds.none { it in NativeYouTubePluginDefinition.mutationTools })
        assertTrue(analytics.toolIds.none { it in NativeYouTubePluginDefinition.mutationTools })
        assertEquals("www.googleapis.com", read.endpointHost)
        assertEquals("youtubeanalytics.googleapis.com", analytics.endpointHost)
    }

    @Test
    fun manifestMutationAndPermissionWideningAreRejected() {
        val read = NativeYouTubePluginDefinition.readManifest
        assertFalse(runCatching {
            read.copy(
                toolIds = read.toolIds + "youtube.upload_video",
                requiredPermissionIds = read.requiredPermissionIds + "youtube.upload"
            ).validate()
        }.isSuccess)
        assertFalse(runCatching {
            read.copy(requiredPermissionIds = setOf("youtube.account.read", "youtube.analytics.read")).validate()
        }.isSuccess)
    }
}
