package com.deadshot.ai.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.deadshot.ai.core.github.GitHubRestClient
import com.deadshot.ai.core.github.GitHubOAuthDeviceFlowClient
import kotlinx.coroutines.Job
import com.deadshot.ai.core.security.ApiKeyVault
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class GitHubConnectionUiState(
    val connected: Boolean = false,
    val hasStoredToken: Boolean = false,
    val login: String? = null,
    val busy: Boolean = false,
    val message: String? = null,
    val deviceUserCode: String? = null,
    val deviceVerificationUri: String? = null,
    val deviceExpiresAtEpochMillis: Long? = null
)

/** GitHub PAT never enters a StateFlow; only identity and operation status are exposed. */
class GitHubConnectorViewModel(
    private val vault: ApiKeyVault,
    private val client: GitHubRestClient,
    private val deviceFlow: GitHubOAuthDeviceFlowClient = GitHubOAuthDeviceFlowClient()
) : ViewModel() {
    private var deviceFlowJob: Job? = null
    private val mutableState = MutableStateFlow(GitHubConnectionUiState())
    val state: StateFlow<GitHubConnectionUiState> = mutableState.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        if (mutableState.value.busy) return
        mutableState.value = mutableState.value.copy(busy = true, message = null)
        viewModelScope.launch {
            try {
                val hasKey = withContext(Dispatchers.IO) {
                    vault.getForAdapter(GITHUB_PROVIDER_ID) != null
                }
                if (!hasKey) {
                    mutableState.value = GitHubConnectionUiState(message = "GitHub is not connected.")
                    return@launch
                }
                verifySavedToken()
            } catch (cancelled: CancellationException) {
                mutableState.value = mutableState.value.copy(
                    connected = false,
                    busy = false,
                    message = "GitHub connection refresh cancelled; refresh again to confirm the saved credential."
                )
                throw cancelled
            } catch (failure: Exception) {
                mutableState.value = GitHubConnectionUiState(
                    connected = false,
                    busy = false,
                    message = "The encrypted GitHub credential could not be checked: " +
                        (failure.message ?: "Android Keystore access failed.")
                )
            } finally {
                mutableState.value = mutableState.value.copy(busy = false)
            }
        }
    }

    fun connect(token: String) {
        val value = token.trim()
        if (value.length !in 20..8_192) {
            mutableState.value = mutableState.value.copy(
                message = "GitHub token length is invalid. No token was saved."
            )
            return
        }
        if (mutableState.value.busy) return
        val previousUiState = mutableState.value
        mutableState.value = previousUiState.copy(
            busy = true,
            message = "Saving token securely and verifying GitHub identity…"
        )
        viewModelScope.launch {
            var previousToken: String? = null
            var previousTokenRead = false
            var newTokenWriteAttempted = false

            suspend fun restorePreviousToken(): Result<Unit> {
                if (!previousTokenRead || !newTokenWriteAttempted) return Result.success(Unit)
                return withContext(NonCancellable + Dispatchers.IO) {
                    runCatching {
                        if (previousToken == null) vault.remove(GITHUB_PROVIDER_ID)
                        else vault.put(GITHUB_PROVIDER_ID, previousToken!!)
                    }
                }
            }

            try {
                previousToken = withContext(Dispatchers.IO) {
                    vault.getForAdapter(GITHUB_PROVIDER_ID)
                }
                previousTokenRead = true
                newTokenWriteAttempted = true
                withContext(Dispatchers.IO) { vault.put(GITHUB_PROVIDER_ID, value) }

                val identity = client.verifyIdentity()
                mutableState.value = GitHubConnectionUiState(
                    connected = true,
                    hasStoredToken = true,
                    login = identity.login,
                    message = "Connected as ${identity.login}. Token remains encrypted in Android Keystore-backed storage."
                )
            } catch (cancelled: CancellationException) {
                val restored = restorePreviousToken()
                mutableState.value = when {
                    restored.isFailure -> GitHubConnectionUiState(
                        connected = false,
                        hasStoredToken = true,
                        message = "Connection cancelled and the previous encrypted token could not be restored. Refresh the connection and rotate/revoke the token as needed."
                    )
                    previousTokenRead && previousToken != null && previousUiState.hasStoredToken ->
                        previousUiState.copy(
                            connected = false,
                            message = "New token verification was cancelled; previous encrypted token was restored. Refresh to verify its identity."
                        )
                    else -> GitHubConnectionUiState(
                        connected = false,
                        message = "GitHub connection cancelled. No unverified token was retained."
                    )
                }
                throw cancelled
            } catch (failure: Exception) {
                val restored = restorePreviousToken()
                mutableState.value = when {
                    restored.isFailure -> GitHubConnectionUiState(
                        connected = false,
                        hasStoredToken = true,
                        message = "GitHub identity verification failed and the previous encrypted token could not be restored. Refresh connection state before further use."
                    )
                    previousTokenRead && previousToken != null && previousUiState.hasStoredToken ->
                        previousUiState.copy(
                            connected = false,
                            message = "New token was rejected; previous encrypted connection was restored. " +
                                (failure.message ?: "GitHub identity verification failed.")
                        )
                    else -> GitHubConnectionUiState(
                        connected = false,
                        message = failure.message ?: "GitHub identity verification failed. Check token scopes and network."
                    )
                }
            } finally {
                mutableState.value = mutableState.value.copy(busy = false)
            }
        }
    }

    /**
     * Public OAuth App Device Flow. No client secret is accepted or stored.
     * Device code and access token never enter the UI state.
     */
    fun connectWithOAuthDeviceFlow(clientId: String) {
        val value = clientId.trim()
        if (!GitHubOAuthDeviceFlowClient.isValidClientId(value)) {
            mutableState.value = mutableState.value.copy(
                message = "GitHub OAuth App Client ID is invalid. Use a public Client ID from an OAuth App with Device Flow enabled."
            )
            return
        }
        if (mutableState.value.busy) return
        val previousUiState = mutableState.value
        mutableState.value = previousUiState.copy(
            busy = true,
            deviceUserCode = null,
            deviceVerificationUri = null,
            deviceExpiresAtEpochMillis = null,
            message = "Requesting GitHub device authorization…"
        )
        deviceFlowJob = viewModelScope.launch {
            var previousToken: String? = null
            var previousTokenRead = false
            var tokenWriteAttempted = false

            suspend fun restorePreviousToken(): Result<Unit> {
                if (!previousTokenRead || !tokenWriteAttempted) return Result.success(Unit)
                return withContext(NonCancellable + Dispatchers.IO) {
                    runCatching {
                        if (previousToken == null) vault.remove(GITHUB_PROVIDER_ID)
                        else vault.put(GITHUB_PROVIDER_ID, previousToken!!)
                    }
                }
            }

            try {
                previousToken = withContext(Dispatchers.IO) {
                    vault.getForAdapter(GITHUB_PROVIDER_ID)
                }
                previousTokenRead = true
                val authorization = deviceFlow.requestDeviceAuthorization(value)
                mutableState.value = mutableState.value.copy(
                    deviceUserCode = authorization.userCode,
                    deviceVerificationUri = authorization.verificationUri,
                    deviceExpiresAtEpochMillis = authorization.expiresAtEpochMillis,
                    message = "Open ${authorization.verificationUri} on this or another device and enter code ${authorization.userCode}. Waiting for explicit GitHub account consent…"
                )
                val token = deviceFlow.awaitAccessToken(value, authorization) { progress ->
                    mutableState.value = mutableState.value.copy(message = progress)
                }
                tokenWriteAttempted = true
                withContext(Dispatchers.IO) { vault.put(GITHUB_PROVIDER_ID, token) }
                val identity = client.verifyIdentity()
                mutableState.value = GitHubConnectionUiState(
                    connected = true,
                    hasStoredToken = true,
                    login = identity.login,
                    message = "GitHub OAuth connected as ${identity.login}. The credential is encrypted in Android Keystore-backed storage."
                )
            } catch (cancelled: CancellationException) {
                val restored = restorePreviousToken()
                mutableState.value = when {
                    restored.isFailure -> GitHubConnectionUiState(
                        connected = false,
                        hasStoredToken = true,
                        message = "OAuth was cancelled and the previous credential could not be restored. Refresh the connection and revoke or rotate credentials if necessary."
                    )
                    previousTokenRead && previousToken != null && previousUiState.hasStoredToken ->
                        previousUiState.copy(
                            connected = false,
                            message = "GitHub OAuth was cancelled; the previous encrypted credential was restored."
                        )
                    else -> GitHubConnectionUiState(
                        connected = false,
                        message = "GitHub OAuth was cancelled. No unverified credential was retained."
                    )
                }
                throw cancelled
            } catch (failure: Exception) {
                val restored = restorePreviousToken()
                mutableState.value = when {
                    restored.isFailure -> GitHubConnectionUiState(
                        connected = false,
                        hasStoredToken = true,
                        message = "GitHub OAuth failed and the previous credential could not be restored. Refresh connection state before using GitHub again."
                    )
                    previousTokenRead && previousToken != null && previousUiState.hasStoredToken ->
                        previousUiState.copy(
                            connected = false,
                            message = "GitHub OAuth was not completed; the previous encrypted credential was restored. " +
                                (failure.message ?: failure.javaClass.simpleName).take(180)
                        )
                    else -> GitHubConnectionUiState(
                        connected = false,
                        message = "GitHub OAuth was not completed: " +
                            (failure.message ?: failure.javaClass.simpleName).take(220)
                    )
                }
            } finally {
                mutableState.value = mutableState.value.copy(
                    busy = false,
                    deviceUserCode = null,
                    deviceVerificationUri = null,
                    deviceExpiresAtEpochMillis = null
                )
                deviceFlowJob = null
            }
        }
    }

    fun cancelOAuthDeviceFlow() {
        deviceFlowJob?.cancel()
    }

    fun disconnect() {
        if (mutableState.value.busy) return
        val previous = mutableState.value
        mutableState.value = previous.copy(busy = true, message = "Removing local GitHub token…")
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { vault.remove(GITHUB_PROVIDER_ID) }
                mutableState.value = GitHubConnectionUiState(
                    message = "Local GitHub token removed. Any remote PAT must be revoked separately in GitHub settings."
                )
            } catch (cancelled: CancellationException) {
                mutableState.value = previous.copy(
                    connected = false,
                    message = "Local token removal was cancelled or interrupted. Refresh before using GitHub again."
                )
                throw cancelled
            } catch (failure: Exception) {
                mutableState.value = previous.copy(
                    connected = false,
                    message = failure.message ?: "The local GitHub token could not be removed."
                )
            } finally {
                mutableState.value = mutableState.value.copy(busy = false)
            }
        }
    }

    private suspend fun verifySavedToken() {
        val identity = client.verifyIdentity()
        mutableState.value = GitHubConnectionUiState(
            connected = true,
            hasStoredToken = true,
            login = identity.login,
            message = "Connected as ${identity.login}."
        )
    }

    private companion object {
        const val GITHUB_PROVIDER_ID = "github"
    }
}
