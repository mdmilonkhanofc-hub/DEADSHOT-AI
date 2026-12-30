package com.deadshot.ai.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.deadshot.ai.core.github.GitHubRestClient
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
    val message: String? = null
)

/** GitHub PAT never enters a StateFlow; only identity and operation status are exposed. */
class GitHubConnectorViewModel(
    private val vault: ApiKeyVault,
    private val client: GitHubRestClient
) : ViewModel() {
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
