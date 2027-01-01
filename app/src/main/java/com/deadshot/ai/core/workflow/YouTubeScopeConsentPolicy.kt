package com.deadshot.ai.core.workflow

/**
 * Pure scope-upgrade policy shared by immediate and user-resolved Google authorization results.
 * A prior read-only token is retained only while it is still valid and an optional-scope
 * upgrade did not return a replacement token carrying the required read permission.
 */
internal object YouTubeScopeConsentPolicy {
    fun canRetainReadOnlySession(
        connected: Boolean,
        token: String?,
        tokenExpiresAtMillis: Long,
        currentScopes: Set<String>,
        requestedScopes: Set<String>,
        readOnlyScope: String,
        optionalScopes: Set<String>,
        nowMillis: Long
    ): Boolean =
        connected &&
            !token.isNullOrBlank() &&
            tokenExpiresAtMillis > nowMillis &&
            readOnlyScope in currentScopes &&
            requestedScopes.any { it in optionalScopes }

    fun mustRetainPreviousReadOnlySession(
        eligiblePreviousSession: Boolean,
        returnedToken: String?,
        grantedScopes: Set<String>,
        readOnlyScope: String
    ): Boolean =
        eligiblePreviousSession &&
            (returnedToken.isNullOrBlank() || readOnlyScope !in grantedScopes)
}
