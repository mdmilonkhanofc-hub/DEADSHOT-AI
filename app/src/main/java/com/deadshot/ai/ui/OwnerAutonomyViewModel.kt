package com.deadshot.ai.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.deadshot.ai.core.security.OwnerAutonomyGrantStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    // The owner explicitly granted non-payment autonomy in the
                    // product instructions. Apply that grant once on first install;
                    // a previously saved OFF/corrupt state is never overwritten.
                    if (!grantStore.isConfigured()) grantStore.setEnabled(true)
                    grantStore.isEnabled()
                }
            }
            mutableState.value = result.fold(
                onSuccess = { enabled ->
                    OwnerAutonomyUiState(
                        enabled = enabled,
                        loading = false,
                        message = if (enabled) {
                            "আপনার নির্দেশ অনুযায়ী non-payment autonomous authority চালু আছে। Payment সব সময় approval চাইবে।"
                        } else {
                            "Saved authority is OFF or could not be verified; autonomous delegation is disabled."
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
            val result = runCatching { withContext(Dispatchers.IO) { grantStore.isEnabled() } }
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
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    grantStore.setEnabled(enabled)
                    grantStore.isEnabled()
                }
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
