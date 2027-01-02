package com.deadshot.ai.core.workflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleYouTubeOAuthScopePolicyTest {
    @Test
    fun connectionDefaultsToReadOnlyScope() {
        assertEquals(
            setOf(GoogleYouTubeOAuthSession.SCOPE_YOUTUBE_READ),
            GoogleYouTubeOAuthSession.READ_ONLY_SCOPES
        )
    }

    @Test
    fun writeAnalyticsAndDriveScopesAreAlwaysOptional() {
        assertTrue(GoogleYouTubeOAuthSession.OPTIONAL_SCOPES.contains(GoogleYouTubeOAuthSession.SCOPE_YOUTUBE_UPLOAD))
        assertTrue(GoogleYouTubeOAuthSession.OPTIONAL_SCOPES.contains(GoogleYouTubeOAuthSession.SCOPE_YOUTUBE_MANAGE))
        assertTrue(GoogleYouTubeOAuthSession.OPTIONAL_SCOPES.contains(GoogleYouTubeOAuthSession.SCOPE_YOUTUBE_ANALYTICS))
        assertTrue(GoogleYouTubeOAuthSession.OPTIONAL_SCOPES.contains(GoogleYouTubeOAuthSession.SCOPE_GOOGLE_DRIVE_READ))
        assertEquals(4, GoogleYouTubeOAuthSession.OPTIONAL_SCOPES.size)
    }

    @Test
    fun readOnlyScopeIsNotAnOptionalWriteScope() {
        assertTrue(GoogleYouTubeOAuthSession.SCOPE_YOUTUBE_READ !in GoogleYouTubeOAuthSession.OPTIONAL_SCOPES)
    }
}
