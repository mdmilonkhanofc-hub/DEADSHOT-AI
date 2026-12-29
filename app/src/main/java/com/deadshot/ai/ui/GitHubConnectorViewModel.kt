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
                val hasKey = try {
                    withContext(Dispatchers.IO) { vault.getForAdapter(GITHUB_PROVIDER_ID) != null }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    mutableState.value = GitHubConnectionUiState(
                        message = "The encrypted GitHub credential could not be read: " +
                            (failure.message ?: "Android Keystore access failed.")
                    )
                    return@launch
                }
                if (!hasKey) {
                    mutableState.value = GitHubConnectionUiState(message = "GitHub is not connected.")
                    return@launch
                }
                verifySavedToken()
            } catch (cancelled: CancellationException) {
                mutableState.value = mutableState.value.copy(
                    connected = false, busy = false,
                    message = "GitHub connection refresh cancelled; refresh again to confirm the saved credential."
                )
                throw cancelled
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
        mutableState.value = previousUiState.copy(busy = true, message = "Saving token securely and verifying GitHub identity…")
        viewModelScope.launch {
            var preservedConnection: GitHubConnectionUiState? = null
            val result = try {
                val previousToken = withContext(Dispatchers.IO) {
                    vault.getForAdapter(GITHUB_PROVIDER_ID)
                }
                withContext(Dispatchers.IO) { vault.put(GITHUB_PROVIDER_ID, value) }
                val identity = try {
                    client.verifyIdentity()
                } catch (failure: Exception) {
                    val restore = withContext(NonCancellable + Dispatchers.IO) {
                        runCatching {
                            if (previousToken == null) {
                                vault.remove(GITHUB_PROVIDER_ID)
                            } else {
                                vault.put(GITHUB_PROVIDER_ID, previousToken)
                            }
                        }
                    }
                    if (restore.isFailure) {
                        throw IllegalStateException(
                            "GitHub identity verification failed and the previous encrypted credential could not be restored.",
                            failure
                        )
                    }
                    if (restore.isSuccess && previousToken != null && previousUiState.hasStoredToken) {
                        preservedConnection = previousUiState
                    }
                    throw failure
                }
                Result.success(identity)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Result.failure(failure)
            }
            try {
                mutableState.value = result.fold(
                    onSuccess = { identity ->
                        GitHubConnectionUiState(
                            connected = true,
                            hasStoredToken = true,
                            login = identity.login,
                            message = "Connected as ${identity.login}. Token remains encrypted in Android Keystore-backed storage."
                        )
                    },
                    onFailure = { failure ->
                        preservedConnection?.copy(
                            busy = false,
                            message = "New token was rejected; previous encrypted connection was restored. " +
                                (failure.message ?: "GitHub identity verification failed.")
                        ) ?: GitHubConnectionUiState(
                            connected = false,
                            message = failure.message ?: "GitHub identity verification failed. Check token scopes and network."
                        )
                    }
                )
            } finally {
                mutableState.value = mutableState.value.copy(busy = false)
            }
        }
    }

    fun disconnect() {
        if (mutableState.value.busy) return
        mutableState.value = mutableState.value.copy(busy = true, message = "Removing local GitHub token…")
        viewModelScope.launch {
            val result = try {
                withContext(Dispatchers.IO) { vault.remove(GITHUB_PROVIDER_ID) }
                Result.success(Unit)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Result.failure(failure)
            }
            try {
                mutableState.value = result.fold(
                    onSuccess = {
                        GitHubConnectionUiState(message = "Local GitHub token removed. Any remote PAT must be revoked separately in GitHub settings.")
                    },
                    onFailure = {
                        GitHubConnectionUiState(
                            connected = false,
                            message = it.message ?: "The local GitHub token could not be removed."
                        )
                    }
                )
            } finally {
                mutableState.value = mutableState.value.copy(busy = false)
            }
        }
    }

    private suspend fun verifySavedToken() {
        val result = try {
            Result.success(client.verifyIdentity())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Result.failure(failure)
        }
        mutableState.value = result.fold(
            onSuccess = { identity ->
                GitHubConnectionUiState(
                    connected = true,
                    hasStoredToken = true,
                    login = identity.login,
                    message = "Connected as ${identity.login}."
                )
            },
            onFailure = {
                GitHubConnectionUiState(
                    connected = false,
                    hasStoredToken = true,
                    message = it.message ?: "Saved GitHub token could not be verified."
                )
            }
        )
    }

    private companion object {
        const val GITHUB_PROVIDER_ID = "github"
    }
}
