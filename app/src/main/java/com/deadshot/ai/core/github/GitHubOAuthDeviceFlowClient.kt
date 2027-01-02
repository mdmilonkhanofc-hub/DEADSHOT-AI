package com.deadshot.ai.core.github

import android.net.Uri
import com.deadshot.ai.core.mcp.McpOAuthPinnedConnectionBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import javax.net.ssl.HttpsURLConnection
import kotlin.coroutines.coroutineContext

/** The device code is intentionally internal and must never be copied into UI state or logs. */
data class GitHubDeviceAuthorization internal constructor(
    internal val deviceCode: String,
    val userCode: String,
    val verificationUri: String,
    val expiresAtEpochMillis: Long,
    internal val intervalSeconds: Long
)

class GitHubOAuthDeviceFlowClient(
    private val openPinnedConnection: (Uri) -> HttpsURLConnection = {
        McpOAuthPinnedConnectionBuilder().openConnection(it) as HttpsURLConnection
    },
    private val nowEpochMillis: () -> Long = { System.currentTimeMillis() },
    private val wait: suspend (Long) -> Unit = { delay(it) }
) {
    suspend fun requestDeviceAuthorization(clientId: String): GitHubDeviceAuthorization {
        require(isValidClientId(clientId)) { "GitHub OAuth App Client ID is invalid." }
        val response = postForm(
            DEVICE_CODE_ENDPOINT,
            linkedMapOf(
                "client_id" to clientId,
                "scope" to REQUIRED_SCOPES
            )
        )
        return parseDeviceAuthorization(response, nowEpochMillis())
    }

    suspend fun awaitAccessToken(
        clientId: String,
        authorization: GitHubDeviceAuthorization,
        onStatus: (String) -> Unit = {}
    ): String {
        require(isValidClientId(clientId))
        require(authorization.expiresAtEpochMillis > nowEpochMillis()) {
            "The GitHub device code has expired. Start a new authorization request."
        }
        var intervalSeconds = authorization.intervalSeconds
        while (nowEpochMillis() < authorization.expiresAtEpochMillis) {
            coroutineContext.ensureActive()
            wait(intervalSeconds * 1_000L)
            coroutineContext.ensureActive()
            val response = postForm(
                ACCESS_TOKEN_ENDPOINT,
                linkedMapOf(
                    "client_id" to clientId,
                    "device_code" to authorization.deviceCode,
                    "grant_type" to DEVICE_GRANT_TYPE
                )
            )
            when (response.optString("error")) {
                "authorization_pending" -> {
                    onStatus("GitHub is waiting for account approval. Keep this screen open or cancel OAuth.")
                }
                "slow_down" -> {
                    intervalSeconds = (intervalSeconds + 5).coerceAtMost(MAX_POLL_INTERVAL_SECONDS)
                    onStatus("GitHub requested slower device-code polling. Waiting ${intervalSeconds} seconds between checks.")
                }
                "access_denied" -> throw SecurityException("GitHub account authorization was denied.")
                "expired_token" -> throw IllegalStateException("The GitHub device code expired. Start a new authorization request.")
                "incorrect_client_credentials" -> throw SecurityException("GitHub rejected this public OAuth Client ID.")
                else -> return parseAccessToken(response)
            }
        }
        throw IllegalStateException("The GitHub device code expired before account approval completed.")
    }

    private suspend fun postForm(endpoint: String, fields: Map<String, String>): JSONObject =
        withContext(Dispatchers.IO) {
            val connection = openPinnedConnection(Uri.parse(endpoint)).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = false
                useCaches = false
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=utf-8")
                setRequestProperty("User-Agent", "DEADSHOT-AI-Android")
            }
            try {
                val body = fields.entries.joinToString("&") { (key, value) ->
                    URLEncoder.encode(key, StandardCharsets.UTF_8.name()) + "=" +
                        URLEncoder.encode(value, StandardCharsets.UTF_8.name())
                }
                connection.outputStream.use { it.write(body.toByteArray(StandardCharsets.UTF_8)) }
                val status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val bytes = stream?.use { input ->
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(4_096)
                    var total = 0
                    while (true) {
                        coroutineContext.ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= MAX_RESPONSE_BYTES) {
                            "GitHub OAuth response exceeds the mobile response-size limit."
                        }
                        output.write(buffer, 0, count)
                    }
                    output.toByteArray()
                } ?: ByteArray(0)
                require(status in 200..299) {
                    "GitHub OAuth endpoint returned HTTP $status."
                }
                JSONObject(String(bytes, StandardCharsets.UTF_8))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } finally {
                connection.disconnect()
            }
        }

    internal fun parseDeviceAuthorization(response: JSONObject, now: Long): GitHubDeviceAuthorization {
        require(response.optString("error").isBlank()) {
            "GitHub could not issue a device authorization code: " + response.optString("error").take(80)
        }
        val deviceCode = response.optString("device_code")
        val userCode = response.optString("user_code")
        val verificationUri = response.optString("verification_uri")
        val expiresIn = response.optLong("expires_in", 0L)
        val interval = response.optLong("interval", 5L)
        require(deviceCode.length in 20..2_048) { "GitHub returned an invalid device code." }
        require(userCode.matches(Regex("[A-Z0-9-]{4,32}"))) { "GitHub returned an invalid user code." }
        val verification = URI(verificationUri)
        require(
            verification.isAbsolute &&
                verification.scheme.equals("https", ignoreCase = true) &&
                verification.host.equals("github.com", ignoreCase = true) &&
                verification.rawPath == "/login/device" &&
                verification.userInfo == null &&
                verification.rawQuery == null &&
                verification.rawFragment == null
        ) { "GitHub returned an unexpected device verification URL." }
        require(expiresIn in 60..1_800) { "GitHub returned an invalid device-code expiry." }
        require(interval in 1..30) { "GitHub returned an invalid device polling interval." }
        return GitHubDeviceAuthorization(
            deviceCode = deviceCode,
            userCode = userCode,
            verificationUri = verification.toString(),
            expiresAtEpochMillis = now + expiresIn * 1_000L,
            intervalSeconds = interval
        )
    }

    internal fun parseAccessToken(response: JSONObject): String {
        val error = response.optString("error")
        require(error.isBlank()) {
            when (error) {
                "authorization_pending", "slow_down" -> "GitHub account authorization is still pending."
                "access_denied" -> "GitHub account authorization was denied."
                "expired_token" -> "The GitHub device code expired."
                else -> "GitHub OAuth failed: " + error.take(80)
            }
        }
        require(response.optLong("expires_in", 0L) == 0L && response.optString("refresh_token").isBlank()) {
            "This OAuth app issues expiring credentials. A secure server-side refresh-token broker is required; this mobile-only public client will not store an unrefreshable token."
        }
        val token = response.optString("access_token").trim()
        require(token.length in 20..8_192) { "GitHub OAuth did not return a valid access token." }
        require(response.optString("token_type").equals("bearer", ignoreCase = true)) {
            "GitHub OAuth returned an unsupported token type."
        }
        val grantedScopes = response.optString("scope")
            .split(Regex("[,\\s]+"))
            .filter(String::isNotBlank)
            .toSet()
        require("repo" in grantedScopes && "read:user" in grantedScopes) {
            "GitHub did not grant the requested read:user and repo scopes. The token was not saved."
        }
        return token
    }

    companion object {
        const val REQUIRED_SCOPES = "read:user repo"
        const val DEVICE_CODE_ENDPOINT = "https://github.com/login/device/code"
        const val ACCESS_TOKEN_ENDPOINT = "https://github.com/login/oauth/access_token"
        const val DEVICE_GRANT_TYPE = "urn:ietf:params:oauth:grant-type:device_code"

        private const val CONNECT_TIMEOUT_MS = 12_000
        private const val READ_TIMEOUT_MS = 20_000
        private const val MAX_RESPONSE_BYTES = 64 * 1024
        private const val MAX_POLL_INTERVAL_SECONDS = 60L

        fun isValidClientId(value: String): Boolean =
            value.length in 8..120 && value.matches(Regex("[A-Za-z0-9._-]+"))
    }
}
