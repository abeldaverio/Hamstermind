package kr.ac.cau.hamstermind.auth

/**
 * Everything the Register screen shows, held by the ViewModel so it survives a
 * rotation. Errors in a `remember` would be wiped by one while the fields
 * stayed filled in.
 */
data class RegisterUiState(
    val email: String = "",
    val pseudo: String = "",
    val password: String = "",
    val emailError: FieldError? = null,
    val pseudoError: FieldError? = null,
    val passwordError: FieldError? = null,
    val formError: FormError? = null,
    /** A call is in flight: the button is disabled, a second tap does nothing. */
    val isSubmitting: Boolean = false,
    /**
     * Set once the account exists and the token is stored. The screen
     * navigates on it, then calls `onRegisteredHandled()` so going back to this
     * screen does not navigate again.
     */
    val registered: Boolean = false,
)
