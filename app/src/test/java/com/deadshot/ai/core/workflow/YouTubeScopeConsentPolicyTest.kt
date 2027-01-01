package com.deadshot.ai.core.workflow

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeScopeConsentPolicyTest {
    private val read = "youtube.readonly"
    private val upload = "youtube.upload"
    private val optional = setOf(upload)

    @Test
    fun optionalScopeDenialRetainsAValidExistingReadOnlySession() {
        val eligible = YouTubeScopeConsentPolicy.canRetainReadOnlySession(
            connected = true,
            token = "existing-read-token",
            tokenExpiresAtMillis = 50_000L,
            currentScopes = setOf(read),
            requestedScopes = setOf(read, upload),
            readOnlyScope = read,
            optionalScopes = optional,
            nowMillis = 10_000L
        )

        assertTrue(eligible)
        assertTrue(
            YouTubeScopeConsentPolicy.mustRetainPreviousReadOnlySession(
                eligiblePreviousSession = eligible,
                returnedToken = "replacement-without-read",
                grantedScopes = setOf(upload),
                readOnlyScope = read
            )
        )
        assertTrue(
            YouTubeScopeConsentPolicy.mustRetainPreviousReadOnlySession(
                eligiblePreviousSession = eligible,
                returnedToken = null,
                grantedScopes = emptySet(),
                readOnlyScope = read
            )
        )
    }

    @Test
    fun acceptsNewTokenWhenGoogleReturnsRequiredReadScope() {
        assertFalse(
            YouTubeScopeConsentPolicy.mustRetainPreviousReadOnlySession(
                eligiblePreviousSession = true,
                returnedToken = "new-token",
                grantedScopes = setOf(read),
                readOnlyScope = read
            )
        )
    }

    @Test
    fun doesNotRetainDisconnectedOrExpiredOrIncompleteOldSession() {
        val base = mapOf(
            "connected" to true,
            "token" to "old-token",
            "expiry" to 50_000L,
            "scopes" to setOf(read),
            "requested" to setOf(read, upload),
            "now" to 10_000L
        )
        fun evaluate(
            connected: Boolean = base.getValue("connected") as Boolean,
            token: String? = base.getValue("token") as String?,
            expiry: Long = base.getValue("expiry") as Long,
            scopes: Set<String> = base.getValue("scopes") as Set<String>,
            requested: Set<String> = base.getValue("requested") as Set<String>,
            now: Long = base.getValue("now") as Long
        ) = YouTubeScopeConsentPolicy.canRetainReadOnlySession(
            connected, token, expiry, scopes, requested, read, optional, now
        )

        assertFalse(evaluate(connected = false))
        assertFalse(evaluate(token = null))
        assertFalse(evaluate(expiry = 10_000L))
        assertFalse(evaluate(scopes = emptySet()))
        assertFalse(evaluate(requested = setOf(read)))
    }
}
