package kr.ac.cau.hamstermind.settings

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
import kr.ac.cau.hamstermind.auth.AuthValidation
import kr.ac.cau.hamstermind.auth.FieldError
import kr.ac.cau.hamstermind.auth.FormError
import kr.ac.cau.hamstermind.net.ApiErrorCode
import kr.ac.cau.hamstermind.net.ApiResult
import kr.ac.cau.hamstermind.net.dto.MeDto
import kr.ac.cau.hamstermind.net.dto.PatchMeRequest

/**
 * Account settings (#67): the Update and Delete of the account's CRUD.
 *
 * Every server error is mapped to a field when it belongs to one (a taken
 * pseudo under the pseudo, a wrong password under the password) and above the
 * block otherwise. The server's `message` is never shown.
 *
 * A 401 on these calls is NOT a logout: PATCH and DELETE /me are
 * `@ChecksPassword`. [ApiAccountRepository] tells a wrong password from a dead
 * session; this class only ever sees the former.
 */
class SettingsViewModel(private val account: AccountRepository) : ViewModel() {

    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(loadError = null) }
        viewModelScope.launch {
            when (val result = account.loadMe()) {
                is ApiResult.Success -> _state.update {
                    it.copy(loading = false, saved = result.data, profile = result.data.toForm())
                }
                is ApiResult.NetworkError -> _state.update { it.copy(loadError = FormError.ServerUnreachable) }
                // A 401 is the session's business (UnauthorizedInterceptor):
                // the app is already on its way to Login.
                is ApiResult.ApiError -> _state.update { it.copy(loadError = FormError.Unexpected(result.httpStatus)) }
            }
        }
    }

    // --- profile ----------------------------------------------------------

    fun onPseudoChange(value: String) = editProfile { copy(pseudo = value, pseudoError = null) }
    fun onEmailChange(value: String) = editProfile { copy(email = value, emailError = null) }
    fun onTitleChange(value: String) = editProfile { copy(title = value, titleError = null) }

    private fun editProfile(change: ProfileForm.() -> ProfileForm) =
        _state.update { it.copy(profile = it.profile.change().copy(error = null, done = false)) }

    fun saveProfile() {
        val current = _state.value
        if (current.profile.isSubmitting) return
        val body = current.profileChanges ?: return

        // Only what changed is checked: an account whose pseudo predates a
        // tighter rule can still edit its title without being told to fix
        // a field it did not touch.
        val pseudoError = body.pseudo?.let(AuthValidation::pseudo)
        val emailError = body.email?.let(AuthValidation::email)
        val titleError = (body.showcaseTitle as? PatchMeRequest.TitleUpdate.Set)?.title
            ?.let(AuthValidation::showcaseTitle)
        if (pseudoError != null || emailError != null || titleError != null) {
            _state.update {
                it.copy(profile = it.profile.copy(pseudoError = pseudoError, emailError = emailError, titleError = titleError))
            }
            return
        }

        _state.update { it.copy(profile = it.profile.copy(isSubmitting = true, error = null, done = false)) }
        viewModelScope.launch {
            val result = account.updateMe(body)
            _state.update { state ->
                when (result) {
                    // The fields take the server's values back: it stores the
                    // pseudo and email in lowercase, and the form must show
                    // what is actually saved.
                    is ApiResult.Success -> state.copy(
                        saved = result.data,
                        profile = result.data.toForm().copy(done = true),
                    )
                    else -> state.copy(profile = state.profile.withError(result))
                }
            }
        }
    }

    private fun ProfileForm.withError(result: ApiResult<*>): ProfileForm {
        val done = copy(isSubmitting = false)
        return when (result) {
            is ApiResult.Success -> done
            is ApiResult.NetworkError -> done.copy(error = FormError.ServerUnreachable)
            is ApiResult.ApiError -> when (result.code) {
                ApiErrorCode.PSEUDO_TAKEN -> done.copy(pseudoError = FieldError.PSEUDO_TAKEN)
                ApiErrorCode.EMAIL_TAKEN -> done.copy(emailError = FieldError.EMAIL_TAKEN)
                ApiErrorCode.VALIDATION_ERROR -> done.copy(error = FormError.ServerRejected)
                else -> done.copy(error = FormError.Unexpected(result.httpStatus))
            }
        }
    }

    // --- password ---------------------------------------------------------

    fun onCurrentPasswordChange(value: String) = editPassword { copy(current = value, currentError = null) }
    fun onNewPasswordChange(value: String) =
        // The confirmation is re-judged on submit: a stale "does not match"
        // under it while the new password is being retyped would be wrong.
        editPassword { copy(new = value, newError = null, confirmError = null) }
    fun onConfirmPasswordChange(value: String) = editPassword { copy(confirm = value, confirmError = null) }

    private fun editPassword(change: PasswordForm.() -> PasswordForm) =
        _state.update { it.copy(password = it.password.change().copy(error = null, done = false)) }

    fun changePassword() {
        val form = _state.value.password
        if (form.isSubmitting) return

        val currentError = AuthValidation.loginField(form.current)
        val newError = AuthValidation.newPassword(form.new)
        val confirmError = when {
            form.confirm.isEmpty() -> FieldError.REQUIRED
            form.confirm != form.new -> FieldError.PASSWORD_MISMATCH
            else -> null
        }
        if (currentError != null || newError != null || confirmError != null) {
            _state.update {
                it.copy(password = form.copy(currentError = currentError, newError = newError, confirmError = confirmError))
            }
            return
        }

        _state.update { it.copy(password = form.copy(isSubmitting = true, error = null, done = false)) }
        viewModelScope.launch {
            // Passwords are sent as typed, never trimmed: a space is a
            // legitimate character in one.
            val result = account.updateMe(PatchMeRequest(currentPassword = form.current, newPassword = form.new))
            _state.update { state ->
                val pending = state.password.copy(isSubmitting = false)
                when (result) {
                    // All three fields emptied: nothing of a password stays on
                    // screen once it has done its job.
                    is ApiResult.Success -> state.copy(saved = result.data, password = PasswordForm(done = true))
                    is ApiResult.NetworkError -> state.copy(password = pending.copy(error = FormError.ServerUnreachable))
                    is ApiResult.ApiError -> state.copy(
                        password = when (result.code) {
                            ApiErrorCode.INVALID_CREDENTIALS -> pending.copy(currentError = FieldError.WRONG_PASSWORD)
                            ApiErrorCode.VALIDATION_ERROR -> pending.copy(error = FormError.ServerRejected)
                            else -> pending.copy(error = FormError.Unexpected(result.httpStatus))
                        },
                    )
                }
            }
        }
    }

    // --- delete -----------------------------------------------------------

    fun openDeleteDialog() = _state.update { it.copy(delete = DeleteForm(dialogOpen = true)) }

    /** Ignored while the DELETE is in flight: its answer must land somewhere. */
    fun closeDeleteDialog() = _state.update {
        if (it.delete.isSubmitting) it else it.copy(delete = DeleteForm())
    }

    fun onDeletePasswordChange(value: String) =
        _state.update { it.copy(delete = it.delete.copy(password = value, passwordError = null, error = null)) }

    fun confirmDelete() {
        val form = _state.value.delete
        if (!form.dialogOpen || form.isSubmitting || form.deleted) return
        AuthValidation.loginField(form.password)?.let { error ->
            _state.update { it.copy(delete = form.copy(passwordError = error)) }
            return
        }

        _state.update { it.copy(delete = form.copy(isSubmitting = true, error = null)) }
        viewModelScope.launch {
            val result = account.deleteAccount(form.password)
            _state.update { state ->
                val pending = state.delete.copy(isSubmitting = false)
                state.copy(
                    delete = when (result) {
                        is ApiResult.Success -> pending.copy(password = "", deleted = true)
                        is ApiResult.NetworkError -> pending.copy(error = FormError.ServerUnreachable)
                        is ApiResult.ApiError -> when (result.code) {
                            // The account is intact and the user stays here.
                            ApiErrorCode.INVALID_CREDENTIALS -> pending.copy(passwordError = FieldError.WRONG_PASSWORD)
                            else -> pending.copy(error = FormError.Unexpected(result.httpStatus))
                        }
                    },
                )
            }
        }
    }

    private fun MeDto.toForm() = ProfileForm(pseudo = pseudo, email = email, title = showcaseTitle.orEmpty())

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as HamstermindApp
                SettingsViewModel(ApiAccountRepository(app.api, app.tokens))
            }
        }
    }
}
