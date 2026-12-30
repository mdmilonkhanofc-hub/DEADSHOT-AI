package com.deadshot.ai.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.deadshot.ai.core.security.OwnerAutonomyGrantStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private suspend fun <T> runOwnerSettingOperation(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (failure: Exception) {
    Result.failure(failure)
}

data class OwnerAutonomyUiState(
    val enabled: Boolean = false,
    val loading: Boolean = true,
    val saving: Boolean = false,
    val message: String? = null
)

class OwnerAutonomyViewModel(
    private val grantStore: OwnerAutonomyGrantStore
) : ViewModel() {
    private val mutableState = MutableStateFlow(OwnerAutonomyUiState())
    val state: StateFlow<OwnerAutonomyUiState> = mutableState.asStateFlow()

    init {
        initializeFromOwnerGrant()
    }

    private fun initializeFromOwnerGrant() {
        viewModelScope.launch {
            val result = try {
                runOwnerSettingOperation {
                    withContext(Dispatchers.IO) {
                        val configured = grantStore.isConfigured()
                        configured to grantStore.isEnabled()
                    }
                }
            } catch (cancelled: CancellationException) {
                mutableState.value = OwnerAutonomyUiState(
                    enabled = false,
                    loading = false,
                    message = "Owner authority initialization cancelled; autonomous execution remains disabled."
                )
                throw cancelled
            }
            mutableState.value = result.fold(
                onSuccess = { (configured, enabled) ->
                    OwnerAutonomyUiState(
                        enabled = enabled,
                        loading = false,
                        message = when {
                            enabled -> "Standing non-payment authority is enabled by your saved Settings choice. Payments always require approval."
                            configured -> "Saved authority is OFF or could not be verified; autonomous delegation remains disabled."
                            else -> "No standing authority has been granted. It remains OFF until you explicitly enable it in Settings. Payments always require approval."
                        }
                    )
                },
                onFailure = {
                    OwnerAutonomyUiState(
                        enabled = false,
                        loading = false,
                        message = "Owner authority could not be initialized safely; autonomous execution is disabled."
                    )
                }
            )
        }
    }

    fun refresh() {
        if (mutableState.value.saving) return
        mutableState.value = mutableState.value.copy(loading = true, message = null)
        viewModelScope.launch {
            val result = try {
                runOwnerSettingOperation { withContext(Dispatchers.IO) { grantStore.isEnabled() } }
            } catch (cancelled: CancellationException) {
                mutableState.value = OwnerAutonomyUiState(
                    enabled = false,
                    loading = false,
                    message = "Owner authority refresh cancelled; autonomous execution remains disabled."
                )
                throw cancelled
            }
            mutableState.value = result.fold(
                onSuccess = { OwnerAutonomyUiState(enabled = it, loading = false) },
                onFailure = {
                    OwnerAutonomyUiState(
                        enabled = false,
                        loading = false,
                        message = "Saved authority could not be verified; autonomous execution is disabled."
                    )
                }
            )
        }
    }

    fun setEnabled(enabled: Boolean) {
        if (mutableState.value.loading || mutableState.value.saving) return
        mutableState.value = mutableState.value.copy(saving = true, message = null)
        viewModelScope.launch {
            val result = try {
                runOwnerSettingOperation {
                    withContext(Dispatchers.IO) {
                        grantStore.setEnabled(enabled)
                        grantStore.isEnabled()
                    }
                }
            } catch (cancelled: CancellationException) {
                mutableState.value = OwnerAutonomyUiState(
                    enabled = false,
                    loading = false,
                    saving = false,
                    message = "Owner authority update cancelled; execution remains disabled until refreshed."
                )
                throw cancelled
            }
            mutableState.value = result.fold(
                onSuccess = { verified ->
                    if (verified == enabled) {
                        OwnerAutonomyUiState(
                            enabled = verified,
                            loading = false,
                            message = if (verified) {
                                "Standing authority saved. Payments still require approval."
                            } else {
                                "Standing authority disabled."
                            }
                        )
                    } else {
                        OwnerAutonomyUiState(
                            enabled = false,
                            loading = false,
                            message = "The saved authority state did not match the requested setting."
                        )
                    }
                },
                onFailure = {
                    OwnerAutonomyUiState(
                        enabled = false,
                        loading = false,
                        message = it.message ?: "Could not save owner authority."
                    )
                }
            )
        }
    }
}
