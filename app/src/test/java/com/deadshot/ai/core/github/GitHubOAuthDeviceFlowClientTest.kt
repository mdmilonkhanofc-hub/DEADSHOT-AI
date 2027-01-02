package com.deadshot.ai.core.github

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubOAuthDeviceFlowClientTest {
    private val client = GitHubOAuthDeviceFlowClient(
        openPinnedConnection = { error("Networking is not used by parser tests.") }
    )

    @Test
    fun acceptsOnlyGitHubDeviceVerificationUrlAndBoundsExpiry() {
        val authorization = client.parseDeviceAuthorization(
            JSONObject()
                .put("device_code", "device-code-value-at-least-twenty")
                .put("user_code", "WDJB-MJHT")
                .put("verification_uri", "https://github.com/login/device")
                .put("expires_in", 900)
                .put("interval", 5),
            now = 1_000L
        )
        assertEquals("WDJB-MJHT", authorization.userCode)
        assertEquals("https://github.com/login/device", authorization.verificationUri)
        assertEquals(901_000L, authorization.expiresAtEpochMillis)
        assertEquals(5L, authorization.intervalSeconds)
    }

    @Test
    fun rejectsForeignVerificationHostAndMalformedCodes() {
        val foreignHost = JSONObject()
            .put("device_code", "device-code-value-at-least-twenty")
            .put("user_code", "WDJB-MJHT")
            .put("verification_uri", "https://attacker.example/login/device")
            .put("expires_in", 900)
            .put("interval", 5)
        assertTrue(runCatching { client.parseDeviceAuthorization(foreignHost, 1_000L) }.isFailure)

        val malformedCode = JSONObject()
            .put("device_code", "short")
            .put("user_code", "bad space")
            .put("verification_uri", "https://github.com/login/device")
            .put("expires_in", 900)
            .put("interval", 5)
        assertTrue(runCatching { client.parseDeviceAuthorization(malformedCode, 1_000L) }.isFailure)
    }

    @Test
    fun onlyAcceptsBearerTokensWithRequestedRepositoryAndIdentityScopes() {
        val token = client.parseAccessToken(
            JSONObject()
                .put("access_token", "gho_012345678901234567890123456789012345")
                .put("token_type", "bearer")
                .put("scope", "read:user,repo")
        )
        assertTrue(token.startsWith("gho_"))
        assertTrue(runCatching {
            client.parseAccessToken(
                JSONObject()
                    .put("access_token", "gho_012345678901234567890123456789012345")
                    .put("token_type", "bearer")
                    .put("scope", "read:user")
            )
        }.isFailure)
        assertTrue(runCatching {
            client.parseAccessToken(
                JSONObject()
                    .put("access_token", "gho_012345678901234567890123456789012345")
                    .put("token_type", "mac")
                    .put("scope", "read:user repo")
            )
        }.isFailure)
    }

    @Test
    fun refusesExpiringTokenWithoutARefreshBroker() {
        assertTrue(runCatching {
            client.parseAccessToken(
                JSONObject()
                    .put("access_token", "gho_012345678901234567890123456789012345")
                    .put("token_type", "bearer")
                    .put("scope", "read:user,repo")
                    .put("expires_in", 3_600)
                    .put("refresh_token", "refresh")
            )
        }.isFailure)
    }

    @Test
    fun acceptsOnlyPublicOAuthClientIds() {
        assertTrue(GitHubOAuthDeviceFlowClient.isValidClientId("Iv1.publicClientId"))
        assertFalse(GitHubOAuthDeviceFlowClient.isValidClientId("client id with spaces"))
        assertFalse(GitHubOAuthDeviceFlowClient.isValidClientId(""))
    }
}
