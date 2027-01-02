package com.deadshot.ai.core.mcp

import androidx.activity.ComponentActivity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import com.deadshot.ai.DeadshotApplication
import kotlinx.coroutines.launch
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.openid.appauth.AppAuthConfiguration
import net.openid.appauth.AuthState
import net.openid.appauth.AuthorizationException
import net.openid.appauth.AuthorizationRequest
import net.openid.appauth.AuthorizationResponse
import net.openid.appauth.AuthorizationService
import net.openid.appauth.AuthorizationServiceConfiguration
import net.openid.appauth.CodeVerifierUtil
import net.openid.appauth.ResponseTypeValues

/**
 * Native OAuth authorization for one owner-approved MCP server. Authorization runs in the
 * system browser/Custom Tab through AppAuth; no WebView, embedded client secret or refresh token
 * is used. The authorization and token requests both carry the MCP resource indicator.
 */
class McpOAuthAuthorizationActivity : ComponentActivity() {
    private var service: AuthorizationService? = null
    private var pendingRequest: AuthorizationRequest? = null
    private var pendingDiscovery: McpOAuthDiscovery? = null
    private var pendingServerId: String? = null
    private var pendingCredentialId: String? = null
    private var removeConfigurationOnFailure = false
    private var finishingWithError = false

    private fun authorizationService(): AuthorizationService =
        service ?: AuthorizationService(
            this,
            AppAuthConfiguration.Builder()
                .setConnectionBuilder(McpOAuthPinnedConnectionBuilder())
                .build()
        ).also { service = it }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        removeConfigurationOnFailure = savedInstanceState?.getBoolean(STATE_REMOVE_ON_FAILURE)
            ?: intent.getBooleanExtra(EXTRA_REMOVE_CONFIGURATION_ON_FAILURE, false)
        if (savedInstanceState != null) {
            pendingServerId = savedInstanceState.getString(STATE_SERVER_ID)
            pendingCredentialId = savedInstanceState.getString(STATE_CREDENTIAL_ID)
            runCatching {
                pendingRequest = AuthorizationRequest.jsonDeserialize(
                    requireNotNull(savedInstanceState.getString(STATE_REQUEST))
                )
                pendingDiscovery = McpOAuthDiscovery(
                    resource = savedInstanceState.getString(STATE_RESOURCE).orEmpty(),
                    resourceMetadataUrl = savedInstanceState.getString(STATE_PRM).orEmpty(),
                    issuer = savedInstanceState.getString(STATE_ISSUER).orEmpty(),
                    authorizationEndpoint = savedInstanceState.getString(STATE_AUTH_ENDPOINT).orEmpty(),
                    tokenEndpoint = savedInstanceState.getString(STATE_TOKEN_ENDPOINT).orEmpty(),
                    revocationEndpoint = savedInstanceState.getString(STATE_REVOCATION_ENDPOINT),
                    scopes = savedInstanceState.getStringArrayList(STATE_SCOPES).orEmpty(),
                    clientIdMetadataDocumentSupported = savedInstanceState.getBoolean(STATE_CIMD),
                    authorizationResponseIssuerSupported = savedInstanceState.getBoolean(STATE_ISS_REQUIRED)
                )
            }.onFailure {
                finishWithError("OAuth authorization state could not be restored.")
            }
        }
        if (pendingRequest == null) {
            lifecycleScope.launch {
                runCatching { beginAuthorization() }
                    .onFailure { finishWithError(safeMessage(it)) }
            }
        }
    }

    private suspend fun beginAuthorization() {
        val intent = intent
        val serverId = requireNotNull(intent.getStringExtra(EXTRA_SERVER_ID))
        val endpoint = requireNotNull(intent.getStringExtra(EXTRA_ENDPOINT))
        val configuredClientId = intent.getStringExtra(EXTRA_CLIENT_ID).orEmpty().trim()
        val clientMetadataUrl = intent.getStringExtra(EXTRA_CLIENT_METADATA_URL).orEmpty().trim()
        val registry = (application as DeadshotApplication).container.mcpServerRegistry
        val configuration = requireNotNull(registry.get(serverId)) {
            "Save the owner-approved MCP server and tool allowlist before starting OAuth."
        }
        require(configuration.endpoint == endpoint && configuration.enabled) {
            "The MCP endpoint changed after owner approval. Save the configuration again."
        }

        val discovery = McpOAuthDiscoveryClient().discover(endpoint)
        val redirectUri = REDIRECT_URI
        val clientId = when {
            configuredClientId.isNotBlank() -> configuredClientId
            clientMetadataUrl.isNotBlank() && discovery.clientIdMetadataDocumentSupported ->
                McpOAuthDiscoveryClient().verifyClientIdMetadataDocument(clientMetadataUrl, redirectUri)
            else -> throw IllegalArgumentException(
                "Enter a pre-registered public OAuth client ID, or a hosted Client ID Metadata Document URL when the server supports it."
            )
        }
        require(clientId.length <= 2_048) { "OAuth client identifier is too long." }

        pendingServerId = serverId
        pendingCredentialId = McpCredentialId.forServer(serverId)
        pendingDiscovery = discovery

        val configurationForAuth = AuthorizationServiceConfiguration(
            Uri.parse(discovery.authorizationEndpoint),
            Uri.parse(discovery.tokenEndpoint)
        )
        val verifier = CodeVerifierUtil.generateRandomCodeVerifier()
        val challenge = CodeVerifierUtil.deriveCodeVerifierChallenge(verifier)
        require(CodeVerifierUtil.getCodeVerifierChallengeMethod() == AuthorizationRequest.CODE_CHALLENGE_METHOD_S256) {
            "This Android device cannot produce PKCE S256; MCP OAuth has been blocked."
        }
        val builder = AuthorizationRequest.Builder(
            configurationForAuth,
            clientId,
            ResponseTypeValues.CODE,
            Uri.parse(redirectUri)
        ).setCodeVerifier(
            verifier,
            challenge,
            AuthorizationRequest.CODE_CHALLENGE_METHOD_S256
        ).setAdditionalParameters(mapOf("resource" to discovery.resource))
        if (discovery.scopes.isNotEmpty()) builder.setScope(discovery.scopes.joinToString(" "))
        val request = builder.build()
        require(request.codeVerifierChallengeMethod == AuthorizationRequest.CODE_CHALLENGE_METHOD_S256) {
            "The generated authorization request did not use PKCE S256."
        }
        pendingRequest = request

        startActivityForResult(
            authorizationService().getAuthorizationRequestIntent(request),
            REQUEST_AUTHORIZATION
        )
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_SERVER_ID, pendingServerId)
        outState.putString(STATE_CREDENTIAL_ID, pendingCredentialId)
        outState.putBoolean(STATE_REMOVE_ON_FAILURE, removeConfigurationOnFailure)
        pendingRequest?.let { outState.putString(STATE_REQUEST, it.jsonSerializeString()) }
        pendingDiscovery?.let { value ->
            outState.putString(STATE_RESOURCE, value.resource)
            outState.putString(STATE_PRM, value.resourceMetadataUrl)
            outState.putString(STATE_ISSUER, value.issuer)
            outState.putString(STATE_AUTH_ENDPOINT, value.authorizationEndpoint)
            outState.putString(STATE_TOKEN_ENDPOINT, value.tokenEndpoint)
            outState.putString(STATE_REVOCATION_ENDPOINT, value.revocationEndpoint)
            outState.putStringArrayList(STATE_SCOPES, ArrayList(value.scopes))
            outState.putBoolean(STATE_CIMD, value.clientIdMetadataDocumentSupported)
            outState.putBoolean(STATE_ISS_REQUIRED, value.authorizationResponseIssuerSupported)
        }
    }

    @Deprecated("AppAuth returns the authorization response through the activity result.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_AUTHORIZATION) return
        if (resultCode != RESULT_OK || data == null) {
            finishWithError("MCP OAuth authorization was cancelled or rejected.")
            return
        }
        val response = AuthorizationResponse.fromIntent(data)
        val exception = AuthorizationException.fromIntent(data)
        if (response == null) {
            finishWithError("MCP OAuth authorization was cancelled or rejected.")
            return
        }
        val request = pendingRequest
        val discovery = pendingDiscovery
        if (request == null || discovery == null || response.state != request.state) {
            finishWithError("MCP OAuth state validation failed.")
            return
        }
        val responseIssuer = response.additionalParameters["iss"]
        if (discovery.authorizationResponseIssuerSupported && responseIssuer.isNullOrBlank()) {
            finishWithError("The authorization server requires an issuer parameter, but the response did not contain one.")
            return
        }
        if (!responseIssuer.isNullOrBlank() && responseIssuer != discovery.issuer) {
            finishWithError("OAuth authorization server issuer mismatch; the code was not exchanged.")
            return
        }
        if (request.codeVerifierChallengeMethod != AuthorizationRequest.CODE_CHALLENGE_METHOD_S256 ||
            request.codeVerifier.isNullOrBlank()
        ) {
            finishWithError("OAuth PKCE S256 validation failed.")
            return
        }

        lifecycleScope.launch {
            runCatching {
                exchangeAndConnect(response, discovery)
            }.onFailure { finishWithError(safeMessage(it)) }
        }
    }

    private suspend fun exchangeAndConnect(
        response: AuthorizationResponse,
        discovery: McpOAuthDiscovery
    ) {
        val serverId = requireNotNull(pendingServerId)
        val credentialId = requireNotNull(pendingCredentialId)
        val authService = authorizationService()
        val state = AuthState(response.request.configuration)
        state.update(response, null)
        val tokenRequest = response.createTokenExchangeRequest(
            mapOf("resource" to discovery.resource)
        )
        val tokenResponse = kotlinx.coroutines.suspendCancellableCoroutine<net.openid.appauth.TokenResponse> { continuation ->
            authService.performTokenRequest(tokenRequest) { token, exception ->
                if (!continuation.isActive) return@performTokenRequest
                when {
                    exception != null -> continuation.resumeWith(
                        Result.failure(IllegalStateException("MCP OAuth token exchange failed."))
                    )
                    token == null -> continuation.resumeWith(
                        Result.failure(IllegalStateException("MCP OAuth did not return a token response."))
                    )
                    else -> continuation.resumeWith(Result.success(token))
                }
            }
        }
        require(!tokenResponse.accessToken.isNullOrBlank()) {
            "MCP OAuth authorization did not return an access token."
        }
        require(tokenResponse.tokenType.equals("Bearer", ignoreCase = true)) {
            "MCP OAuth returned an unsupported access-token type."
        }
        state.update(tokenResponse, null)

        val container = (application as DeadshotApplication).container
        container.apiKeyVault.put(
            credentialId,
            MCP_OAUTH_STATE_PREFIX + state.jsonSerializeString()
        )
        // Discover tools only after the encrypted OAuth state is durable. The owner
        // never enters an endpoint or tool ID; all discovered tools default to HIGH_RISK
        // until the host has a trusted provider-specific risk policy.
        val discoveredTools = container.mcpServerManager.discoverTools(serverId)
        container.mcpServerManager.approveDiscoveredTools(serverId, discoveredTools)
        val marketplaceItems = container.pluginMarketplaceManager.refreshCatalog()
        val plugin = marketplaceItems.firstOrNull { it.manifest.serverId == serverId }
            ?: throw IllegalStateException("The connected app did not register a Plugin Marketplace entry.")
        container.pluginMarketplaceManager.install(
            pluginId = plugin.manifest.id,
            approvedPermissions = plugin.manifest.requiredPermissionIds
        )
        container.pluginMarketplaceManager.enable(plugin.manifest.id)
        setResult(RESULT_OK)
        Toast.makeText(this, "App connected and enabled in the Plugin Marketplace.", Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun safeMessage(failure: Throwable): String =
        when (failure) {
            is java.net.UnknownHostException -> "OAuth host could not be resolved."
            is java.io.IOException -> failure.message?.take(160) ?: "OAuth network operation failed."
            is SecurityException -> failure.message?.take(160) ?: "OAuth security validation failed."
            else -> failure.message?.take(160) ?: "MCP OAuth authorization failed."
        }

    /**
     * Public Marketplace onboarding creates a staged, enabled-but-tokenless connector
     * before opening OAuth. On every OAuth/discovery/token/handshake failure, remove only
     * that staged record and revoke any token already received. Settings-initiated OAuth
     * keeps its existing connector configuration on failure.
     */
    private fun finishWithError(message: String) {
        if (finishingWithError || isFinishing) return
        finishingWithError = true
        setResult(RESULT_CANCELED)
        lifecycleScope.launch {
            if (McpOAuthFailureCleanupPolicy.shouldRemoveConfiguration(removeConfigurationOnFailure)) {
                val serverId = pendingServerId ?: intent.getStringExtra(EXTRA_SERVER_ID)
                if (!serverId.isNullOrBlank()) {
                    withContext(NonCancellable) {
                        val container = (application as DeadshotApplication).container
                        val installed = runCatching {
                            container.pluginMarketplaceManager.refreshCatalog()
                                .firstOrNull { it.manifest.serverId == serverId && it.installed != null }
                        }.getOrNull()
                        if (installed != null) {
                            runCatching { container.pluginMarketplaceManager.uninstall(installed.manifest.id) }
                        }
                        runCatching { container.mcpServerManager.remove(serverId) }
                    }
                }
            }
            Toast.makeText(this@McpOAuthAuthorizationActivity, message, Toast.LENGTH_LONG).show()
            finish()
        }
    }

    override fun onDestroy() {
        service?.dispose()
        service = null
        super.onDestroy()
    }

    companion object {
        const val REDIRECT_URI = "com.deadshot.ai.mcp.oauth:/oauth2redirect"
        const val EXTRA_SERVER_ID = "mcp.oauth.server_id"
        const val EXTRA_ENDPOINT = "mcp.oauth.endpoint"
        const val EXTRA_CLIENT_ID = "mcp.oauth.client_id"
        const val EXTRA_CLIENT_METADATA_URL = "mcp.oauth.client_metadata_url"
        /** Remove a connector created solely for Marketplace onboarding when OAuth fails. */
        const val EXTRA_REMOVE_CONFIGURATION_ON_FAILURE = "mcp.oauth.remove_configuration_on_failure"

        private const val STATE_REMOVE_ON_FAILURE = "oauth.state.remove_on_failure"
        private const val REQUEST_AUTHORIZATION = 7104
        private const val STATE_SERVER_ID = "oauth.state.server_id"
        private const val STATE_CREDENTIAL_ID = "oauth.state.credential_id"
        private const val STATE_REQUEST = "oauth.state.request"
        private const val STATE_RESOURCE = "oauth.state.resource"
        private const val STATE_PRM = "oauth.state.prm"
        private const val STATE_ISSUER = "oauth.state.issuer"
        private const val STATE_AUTH_ENDPOINT = "oauth.state.auth_endpoint"
        private const val STATE_TOKEN_ENDPOINT = "oauth.state.token_endpoint"
        private const val STATE_REVOCATION_ENDPOINT = "oauth.state.revocation_endpoint"
        private const val STATE_SCOPES = "oauth.state.scopes"
        private const val STATE_CIMD = "oauth.state.cimd"
        private const val STATE_ISS_REQUIRED = "oauth.state.iss_required"
    }
}
