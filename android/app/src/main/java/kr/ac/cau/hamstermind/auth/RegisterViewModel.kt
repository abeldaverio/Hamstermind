package kr.ac.cau.hamstermind.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kr.ac.cau.hamstermind.HamstermindApp
import kr.ac.cau.hamstermind.net.ApiErrorCode
import kr.ac.cau.hamstermind.net.ApiResult

class RegisterViewModel(private val auth: AuthRepository) : ViewModel() {

    private val _state = MutableStateFlow(RegisterUiState())
    val state: StateFlow<RegisterUiState> = _state.asStateFlow()

    // Editing a field clears ITS error: the message described the old value.
    // The form-level error goes too, it is about the previous attempt.

    fun onEmailChange(value: String) =
        _state.update { it.copy(email = value, emailError = null, formError = null) }

    fun onPseudoChange(value: String) =
        _state.update { it.copy(pseudo = value, pseudoError = null, formError = null) }

    fun onPasswordChange(value: String) =
        _state.update { it.copy(password = value, passwordError = null, formError = null) }

    fun submit() {
        val current = _state.value
        // The disabled button is the visible barrier; this is the real one,
        // since two taps can land before the recomposition that disables it.
        if (current.isSubmitting || current.registered) return

        // Trimmed, because keyboards append a space after an autocompleted
        // word and the server would reject it. The password is sent as typed:
        // spaces in a password are characters.
        val email = current.email.trim()
        val pseudo = current.pseudo.trim()
        val emailError = AuthValidation.email(email)
        val pseudoError = AuthValidation.pseudo(pseudo)
        val passwordError = AuthValidation.newPassword(current.password)

        if (emailError != null || pseudoError != null || passwordError != null) {
            _state.update {
                it.copy(
                    emailError = emailError,
                    pseudoError = pseudoError,
                    passwordError = passwordError,
                    formError = null,
                )
            }
            return
        }

        _state.update { it.copy(isSubmitting = true, formError = null) }
        viewModelScope.launch {
            val result = auth.register(email, pseudo, current.password)
            _state.update { it.withResult(result) }
        }
    }

    fun onRegisteredHandled() = _state.update { it.copy(registered = false) }

    private fun RegisterUiState.withResult(result: ApiResult<*>): RegisterUiState {
        val done = copy(isSubmitting = false)
        return when (result) {
            // The password has no reason to stay in memory any more.
            is ApiResult.Success -> done.copy(registered = true, password = "")
            is ApiResult.NetworkError -> done.copy(formError = FormError.ServerUnreachable)
            is ApiResult.ApiError -> when (result.code) {
                ApiErrorCode.EMAIL_TAKEN -> done.copy(emailError = FieldError.EMAIL_TAKEN)
                ApiErrorCode.PSEUDO_TAKEN -> done.copy(pseudoError = FieldError.PSEUDO_TAKEN)
                ApiErrorCode.VALIDATION_ERROR -> done.copy(formError = FormError.ServerRejected)
                else -> done.copy(formError = FormError.Unexpected(result.httpStatus))
            }
        }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                RegisterViewModel((this[APPLICATION_KEY] as HamstermindApp).authRepository)
            }
        }
    }
}
