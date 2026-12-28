package com.kinsync.android.ui.pairing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.kinsync.android.network.ApiFailure
import com.kinsync.android.network.ApiResult
import com.kinsync.android.pairing.LinkedPerson
import com.kinsync.android.pairing.PairingLimits
import com.kinsync.android.pairing.PairingRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CaregiverUiState(
    /** The elders this caregiver is linked to; null until the list was loaded once. */
    val elders: List<LinkedPerson>? = null,
    val code: String = "",
    val isRedeeming: Boolean = false,
    /** Name of the elder who was connected last. */
    val justConnected: String? = null,
    val listFailure: ApiFailure? = null,
    val redeemFailure: ApiFailure? = null,
) {
    val canRedeem: Boolean
        get() = !isRedeeming && code.length == PairingLimits.CODE_LENGTH
}

/** The caregiver's side of pairing (FR-1.3). */
class CaregiverViewModel(private val repository: PairingRepository) : ViewModel() {
    private val _state = MutableStateFlow(CaregiverUiState())
    val state: StateFlow<CaregiverUiState> = _state.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            val result = repository.listPairings()
            _state.update { current ->
                when (result) {
                    is ApiResult.Failure -> current.copy(listFailure = result.reason)
                    is ApiResult.Success -> current.copy(elders = result.value, listFailure = null)
                }
            }
        }
    }

    /** Keeps the digits only, so a code typed or pasted as "042 917" works too. */
    fun onCodeChange(input: String) {
        val digits = input.filter { it in '0'..'9' }.take(PairingLimits.CODE_LENGTH)
        _state.update { it.copy(code = digits, redeemFailure = null) }
    }

    fun redeem() {
        val current = _state.value
        if (!current.canRedeem) return
        _state.update { it.copy(isRedeeming = true, redeemFailure = null, justConnected = null) }
        viewModelScope.launch {
            when (val result = repository.redeemPairingCode(current.code)) {
                is ApiResult.Failure -> _state.update {
                    it.copy(isRedeeming = false, redeemFailure = result.reason)
                }
                is ApiResult.Success -> {
                    _state.update {
                        it.copy(isRedeeming = false, code = "", justConnected = result.value.displayName)
                    }
                    refresh()
                }
            }
        }
    }

    class Factory(private val repository: PairingRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(CaregiverViewModel::class.java)) {
                "Unknown ViewModel class: $modelClass"
            }
            return CaregiverViewModel(repository) as T
        }
    }
}
