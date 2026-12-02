package kr.ac.cau.hamstermind.auth

/** Same shape as [RegisterUiState], minus the pseudo. Held by the ViewModel so it survives a rotation. */
data class LoginUiState(
    val email: String = "",
    /** Never pre-filled, never carried over from Register: always starts empty. */
    val password: String = "",
    /** Only ever REQUIRED: login validates nothing else, see AuthValidation.loginField. */
    val emailError: FieldError? = null,
    val passwordError: FieldError? = null,
    /** Wrong credentials, server unreachable or unexpected: above the form, never under a field. */
    val formError: FormError? = null,
    val isSubmitting: Boolean = false,
    /** Set once the token is stored; cleared by `onLoggedInHandled()`. */
    val loggedIn: Boolean = false,
)
