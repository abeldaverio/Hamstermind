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

class LoginViewModel(private val auth: AuthRepository) : ViewModel() {

    private val _state = MutableStateFlow(LoginUiState())
    val state: StateFlow<LoginUiState> = _state.asStateFlow()

    fun onEmailChange(value: String) =
        _state.update { it.copy(email = value, emailError = null, formError = null) }

    fun onPasswordChange(value: String) =
        _state.update { it.copy(password = value, passwordError = null, formError = null) }

    fun submit() {
        val current = _state.value
        if (current.isSubmitting || current.loggedIn) return

        // Trimmed like on Register: a keyboard's trailing space after an
        // autocompleted address would otherwise be a wrong-credentials error
        // the user cannot see. The password is sent as typed.
        val email = current.email.trim()
        val emailError = AuthValidation.loginField(email)
        val passwordError = AuthValidation.loginField(current.password)
        if (emailError != null || passwordError != null) {
            _state.update { it.copy(emailError = emailError, passwordError = passwordError, formError = null) }
            return
        }

        _state.update { it.copy(isSubmitting = true, formError = null) }
        viewModelScope.launch {
            val result = auth.login(email, current.password)
            _state.update { it.withResult(result) }
        }
    }

    fun onLoggedInHandled() = _state.update { it.copy(loggedIn = false) }

    private fun LoginUiState.withResult(result: ApiResult<*>): LoginUiState {
        val done = copy(isSubmitting = false)
        return when (result) {
            is ApiResult.Success -> done.copy(loggedIn = true, password = "")
            is ApiResult.NetworkError -> done.copy(formError = FormError.ServerUnreachable)
            is ApiResult.ApiError -> when (result.code) {
                // VALIDATION_ERROR here can only mean a malformed email, since
                // the password just has to be non-empty. No account can have
                // that email, so it gets the same answer as an unknown one:
                // the user sees one consistent "wrong credentials" message.
                ApiErrorCode.INVALID_CREDENTIALS,
                ApiErrorCode.VALIDATION_ERROR,
                -> done.copy(formError = FormError.InvalidCredentials)
                else -> done.copy(formError = FormError.Unexpected(result.httpStatus))
            }
        }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                LoginViewModel((this[APPLICATION_KEY] as HamstermindApp).authRepository)
            }
        }
    }
}
