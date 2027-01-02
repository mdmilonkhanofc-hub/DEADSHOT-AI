package com.deadshot.ai.core.workflow

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Google Identity OAuth session. Access tokens remain in memory; no refresh token or client secret is stored on-device. */
class GoogleYouTubeOAuthSession(context: Context) : CreatorYouTubeOAuthSession {
    private val appContext = context.applicationContext
    @Volatile private var token: String? = null
    @Volatile private var connected: Boolean = false
    @Volatile private var scopes: Set<String> = emptySet()
    @Volatile private var tokenExpiresAtMillis: Long = 0L
    @Volatile private var requestedScopes: Set<String> = READ_ONLY_SCOPES

    val connectedState = androidx.compose.runtime.mutableStateOf(false)
    val statusState = androidx.compose.runtime.mutableStateOf("NOT CONNECTED")
    val scopesState = androidx.compose.runtime.mutableStateOf<Set<String>>(emptySet())

    /** Requests read-only access by default. Write scopes are added only by a separate owner action. */
    fun beginAuthorization(
        activity: Activity,
        launcher: ActivityResultLauncher<IntentSenderRequest>,
        additionalScopes: Set<String> = emptySet()
    ) {
        require(additionalScopes.all { it in OPTIONAL_SCOPES }) {
            "Only explicitly supported YouTube and Google Drive scopes can be requested."
        }
        val previousToken = token
        val previousScopes = scopes
        val previousTokenExpiry = tokenExpiresAtMillis
        val previousConnected = connected
        // Preserve optional scopes the owner previously granted while requesting a new one.
        // This avoids silently dropping YouTube upload/analytics consent when adding Drive read.
        requestedScopes = READ_ONLY_SCOPES + previousScopes.intersect(OPTIONAL_SCOPES) + additionalScopes
        val canRetainReadOnlySession = YouTubeScopeConsentPolicy.canRetainReadOnlySession(
            connected = previousConnected,
            token = previousToken,
            tokenExpiresAtMillis = previousTokenExpiry,
            currentScopes = previousScopes,
            requestedScopes = requestedScopes,
            readOnlyScope = SCOPE_YOUTUBE_READ,
            optionalScopes = OPTIONAL_SCOPES,
            nowMillis = System.currentTimeMillis()
        )
        statusState.value = "REQUESTING GOOGLE PERMISSION · " + requestedScopes.size + " SCOPES"
        Identity.getAuthorizationClient(activity).authorize(buildRequest())
            .addOnSuccessListener { result ->
                if (result.hasResolution()) {
                    val pending = result.pendingIntent
                    if (pending == null) {
                        statusState.value = "AUTHORIZATION NEEDS USER ACTION"
                    } else {
                        runCatching {
                            launcher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
                        }.onFailure { statusState.value = "AUTHORIZATION COULD NOT OPEN: ${it.message}" }
                    }
                } else {
                    val granted = result.grantedScopes.orEmpty().toSet()
                    if (YouTubeScopeConsentPolicy.mustRetainPreviousReadOnlySession(
                            eligiblePreviousSession = canRetainReadOnlySession,
                            returnedToken = result.accessToken,
                            grantedScopes = granted,
                            readOnlyScope = SCOPE_YOUTUBE_READ
                        )
                    ) {
                        requestedScopes = READ_ONLY_SCOPES + previousScopes.intersect(OPTIONAL_SCOPES)
                        connectedState.value = true
                        connected = true
                        scopes = previousScopes
                        scopesState.value = previousScopes
                        token = previousToken
                        tokenExpiresAtMillis = previousTokenExpiry
                        statusState.value = "OPTIONAL SCOPE NOT GRANTED · EXISTING READ-ONLY SESSION RETAINED"
                    } else {
                        accept(result.accessToken, result.grantedScopes)
                    }
                }
            }
            .addOnFailureListener { error ->
                if (connected && SCOPE_YOUTUBE_READ in scopes) {
                    requestedScopes = READ_ONLY_SCOPES + scopes.intersect(OPTIONAL_SCOPES)
                    connectedState.value = true
                    statusState.value = "OPTIONAL SCOPE NOT GRANTED · EXISTING READ-ONLY SESSION RETAINED"
                } else {
                    token = null
                    scopes = emptySet()
                    scopesState.value = emptySet()
                    tokenExpiresAtMillis = 0L
                    connected = false
                    connectedState.value = false
                    statusState.value = "GOOGLE AUTHORIZATION FAILED"
                }
            }
    }

    fun completeAuthorization(activity: Activity, data: Intent?): Boolean {
        if (data == null) {
            if (connected && SCOPE_YOUTUBE_READ in scopes && requestedScopes.any { it in OPTIONAL_SCOPES }) {
                requestedScopes = READ_ONLY_SCOPES + scopes.intersect(OPTIONAL_SCOPES)
                connectedState.value = true
                statusState.value = "OPTIONAL SCOPE CANCELLED · EXISTING READ-ONLY SESSION RETAINED"
                return true
            }
            statusState.value = "GOOGLE AUTHORIZATION CANCELLED"
            token = null
            scopes = emptySet()
            scopesState.value = emptySet()
            tokenExpiresAtMillis = 0L
            connectedState.value = false
            connected = false
            requestedScopes = READ_ONLY_SCOPES
            return false
        }
        val previousToken = token
        val previousScopes = scopes
        val previousTokenExpiry = tokenExpiresAtMillis
        val previousConnected = connected
        val requestedForThisFlow = requestedScopes
        val canRetainReadOnlySession = YouTubeScopeConsentPolicy.canRetainReadOnlySession(
            connected = previousConnected,
            token = previousToken,
            tokenExpiresAtMillis = previousTokenExpiry,
            currentScopes = previousScopes,
            requestedScopes = requestedForThisFlow,
            readOnlyScope = SCOPE_YOUTUBE_READ,
            optionalScopes = OPTIONAL_SCOPES,
            nowMillis = System.currentTimeMillis()
        )

        fun retainReadOnlySession(status: String): Boolean {
            token = previousToken
            scopes = previousScopes
            scopesState.value = previousScopes
            tokenExpiresAtMillis = previousTokenExpiry
            connectedState.value = true
            connected = true
            requestedScopes = READ_ONLY_SCOPES + previousScopes.intersect(OPTIONAL_SCOPES)
            statusState.value = status
            return true
        }

        return runCatching {
            val result = Identity.getAuthorizationClient(activity).getAuthorizationResultFromIntent(data)
            check(!result.hasResolution()) { "Google authorization did not complete." }
            accept(result.accessToken, result.grantedScopes)
            if (!connectedState.value && canRetainReadOnlySession) {
                // Missing read consent in an optional-scope flow must not erase the
                // already-authorized read-only session.
                retainReadOnlySession("OPTIONAL SCOPE NOT GRANTED · EXISTING READ-ONLY SESSION RETAINED")
            } else {
                connectedState.value
            }
        }.getOrElse { error ->
            if (canRetainReadOnlySession) {
                retainReadOnlySession("OPTIONAL SCOPE FAILED · EXISTING READ-ONLY SESSION RETAINED")
            } else {
                token = null
                scopes = emptySet()
                scopesState.value = emptySet()
                tokenExpiresAtMillis = 0L
                connectedState.value = false
                connected = false
                requestedScopes = READ_ONLY_SCOPES
                statusState.value = "GOOGLE AUTHORIZATION FAILED: ${error.message ?: "Unknown error"}"
                false
            }
        }
    }

    fun disconnectLocalSession() {
        token = null
        scopes = emptySet()
        scopesState.value = emptySet()
        tokenExpiresAtMillis = 0L
        connectedState.value = false
        connected = false
        statusState.value = "NOT CONNECTED"
    }

    override suspend fun accessToken(): String? {
        val current = token
        if (!current.isNullOrBlank() && System.currentTimeMillis() < tokenExpiresAtMillis) {
            return current
        }
        check(scopes.isNotEmpty()) { "Connect your Google/YouTube account in DEADSHOT Security settings first." }
        // Do not block an IO thread in Tasks.await(): the suspend caller can cancel
        // immediately, and a late Google callback is ignored after cancellation.
        val result = suspendCancellableCoroutine { continuation ->
            Identity.getAuthorizationClient(appContext).authorize(buildRequest())
                .addOnCompleteListener { completed ->
                    if (!continuation.isActive) return@addOnCompleteListener
                    if (completed.isSuccessful) {
                        val value = completed.result
                        if (value != null) continuation.resume(value)
                        else continuation.resumeWithException(
                            IllegalStateException("Google authorization returned no result.")
                        )
                    } else {
                        continuation.resumeWithException(
                            completed.exception ?: IllegalStateException("Google authorization failed.")
                        )
                    }
                }
        }
        check(!result.hasResolution()) {
            "Google needs renewed consent. Open DEADSHOT Security and reconnect YouTube."
        }
        accept(result.accessToken, result.grantedScopes)
        return token?.takeIf(String::isNotBlank)
    }

    override suspend fun grantedScopes(): Set<String> = scopes
    override suspend fun isConnected(): Boolean = scopes.contains(SCOPE_YOUTUBE_READ) && connected

    private fun accept(accessToken: String?, grantedScopes: List<String>?) {
        val requestedForThisFlow = requestedScopes
        val granted = grantedScopes.orEmpty().toSet()
        val received = accessToken?.takeIf(String::isNotBlank)
        if (received == null || SCOPE_YOUTUBE_READ !in granted) {
            token = null
            scopes = granted
            scopesState.value = granted
            tokenExpiresAtMillis = 0L
            connectedState.value = false
            connected = false
            requestedScopes = READ_ONLY_SCOPES
            statusState.value = "YOUTUBE READ ACCESS WAS NOT GRANTED"
            return
        }
        token = received
        scopes = granted
        scopesState.value = granted
        requestedScopes = READ_ONLY_SCOPES + granted.intersect(OPTIONAL_SCOPES)
        tokenExpiresAtMillis = System.currentTimeMillis() + TOKEN_LIFETIME_MILLIS
        connectedState.value = true
        connected = true
        statusState.value = if (
            requestedForThisFlow.any { it in OPTIONAL_SCOPES } &&
            !granted.containsAll(requestedForThisFlow)
        ) {
            "CONNECTED READ-ONLY · OPTIONAL SCOPE NOT GRANTED"
        } else {
            "CONNECTED · " + granted.size + " PERMISSIONS GRANTED"
        }
    }

    private fun buildRequest() = AuthorizationRequest.builder()
        .setRequestedScopes(requestedScopes.map(::Scope))
        .build()

    companion object {
        const val SCOPE_YOUTUBE_READ = "https://www.googleapis.com/auth/youtube.readonly"
        const val SCOPE_YOUTUBE_UPLOAD = "https://www.googleapis.com/auth/youtube.upload"
        const val SCOPE_YOUTUBE_MANAGE = "https://www.googleapis.com/auth/youtube"
        const val SCOPE_YOUTUBE_ANALYTICS = "https://www.googleapis.com/auth/yt-analytics.readonly"
        const val SCOPE_GOOGLE_DRIVE_READ = "https://www.googleapis.com/auth/drive.readonly"
        const val TOKEN_LIFETIME_MILLIS = 55L * 60L * 1000L
        val READ_ONLY_SCOPES = setOf(SCOPE_YOUTUBE_READ)
        val OPTIONAL_SCOPES = setOf(SCOPE_YOUTUBE_UPLOAD, SCOPE_YOUTUBE_MANAGE, SCOPE_YOUTUBE_ANALYTICS, SCOPE_GOOGLE_DRIVE_READ)
    }
}
