package com.kinsync.android.ui.pairing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.kinsync.android.network.ApiFailure
import com.kinsync.android.network.ApiResult
import com.kinsync.android.pairing.DisplayName
import com.kinsync.android.pairing.PairingRepository
import com.kinsync.android.pairing.ProfileRole
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class RegistrationUiState(
    val name: String = "",
    val isSending: Boolean = false,
    val failure: ApiFailure? = null,
) {
    val canSend: Boolean
        get() = !isSending && DisplayName.normalize(name) != null
}

/** Asks for a name and registers this phone. Success shows as a new [PairingRepository.session]. */
class RegistrationViewModel(
    private val role: ProfileRole,
    private val repository: PairingRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(RegistrationUiState())
    val state: StateFlow<RegistrationUiState> = _state.asStateFlow()

    fun onNameChange(input: String) {
        _state.update { it.copy(name = DisplayName.limitInput(input), failure = null) }
    }

    fun register() {
        if (!_state.value.canSend) return
        val name = DisplayName.normalize(_state.value.name) ?: return
        _state.update { it.copy(isSending = true, failure = null) }
        viewModelScope.launch {
            val result = repository.register(role, name)
            _state.update { it.copy(isSending = false, failure = (result as? ApiResult.Failure)?.reason) }
        }
    }

    class Factory(
        private val role: ProfileRole,
        private val repository: PairingRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(RegistrationViewModel::class.java)) {
                "Unknown ViewModel class: $modelClass"
            }
            return RegistrationViewModel(role, repository) as T
        }
    }
}
