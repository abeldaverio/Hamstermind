package kr.ac.cau.hamstermind.auth

/**
 * The client-side copy of the server's rules for a new account
 * (`api/src/schemas/identity.ts` and `auth.ts`, issue 4.1).
 *
 * It must be EXACTLY as strict as the server. Looser, and the user gets a 422
 * that no field points at. Stricter, and they cannot create an account the
 * server would have accepted. So every rule here is copied, not approximated,
 * and `AuthValidationTest` pins the boundaries.
 *
 * Note the mock on `main` still accepts a pseudo up to 255 characters of any
 * kind; the real handler (branch `phase-1-auth`) is what these rules follow.
 */
object AuthValidation {

    const val PSEUDO_MIN = 3
    const val PSEUDO_MAX = 24
    const val PASSWORD_MIN = 8
    const val PASSWORD_MAX = 200
    const val EMAIL_MAX = 255
    /** `showcase_title` in `api/src/schemas/me.ts`. */
    const val SHOWCASE_TITLE_MAX = 128

    /**
     * zod 4's `z.email()` pattern, copied verbatim from
     * `api/node_modules/zod/v4/core/regexes.js` (zod 4.6.7). A hand-written
     * "looks like an email" regex would disagree with it at the edges
     * (`a@b.c`, `a..b@c.com`, `"quoted"@c.com`), each one a 422 with no field
     * to show it on.
     */
    private val EMAIL = Regex(
        "^(?:[A-Za-z0-9_'+\\-]+\\.)*[A-Za-z0-9_'+\\-]*[A-Za-z0-9_+-]@(?:[A-Za-z0-9][A-Za-z0-9\\-]*\\.)+[A-Za-z]{2,}$",
    )

    /** A pseudo is the path segment of `GET /users/{pseudo}`, hence the character set. */
    private val PSEUDO = Regex("^[a-zA-Z0-9_-]+$")

    fun email(email: String): FieldError? = when {
        email.isEmpty() -> FieldError.REQUIRED
        email.length > EMAIL_MAX -> FieldError.EMAIL_TOO_LONG
        !EMAIL.matches(email) -> FieldError.EMAIL_INVALID
        else -> null
    }

    fun pseudo(pseudo: String): FieldError? = when {
        pseudo.isEmpty() -> FieldError.REQUIRED
        pseudo.length !in PSEUDO_MIN..PSEUDO_MAX -> FieldError.PSEUDO_LENGTH
        !PSEUDO.matches(pseudo) -> FieldError.PSEUDO_CHARACTERS
        else -> null
    }

    /**
     * Login checks a field is filled in and nothing else: no email format, no
     * password length. An account created before a rule tightened must stay
     * reachable from its own login screen.
     */
    fun loginField(value: String): FieldError? = if (value.isEmpty()) FieldError.REQUIRED else null

    /** For a password being CHOSEN. Login only checks it is non-empty, see [loginField]. */
    fun newPassword(password: String): FieldError? = when {
        password.isEmpty() -> FieldError.REQUIRED
        password.length < PASSWORD_MIN -> FieldError.PASSWORD_TOO_SHORT
        password.length > PASSWORD_MAX -> FieldError.PASSWORD_TOO_LONG
        else -> null
    }

    /** Counted in UTF-16 units, like zod's `.max()` on a JS string. */
    fun showcaseTitle(title: String): FieldError? =
        if (title.length > SHOWCASE_TITLE_MAX) FieldError.TITLE_TOO_LONG else null
}

/**
 * What is wrong with one field. Kept free of Android resources so the
 * ViewModels stay testable on the JVM; the screen maps each one to a string
 * resource. Never show the server's `message`: it is English and technical.
 */
enum class FieldError {
    REQUIRED,
    EMAIL_INVALID,
    EMAIL_TOO_LONG,
    EMAIL_TAKEN,
    PSEUDO_LENGTH,
    PSEUDO_CHARACTERS,
    PSEUDO_TAKEN,
    PASSWORD_TOO_SHORT,
    PASSWORD_TOO_LONG,
    /** Settings (#67): the current password typed to confirm a change is wrong. */
    WRONG_PASSWORD,
    /** Settings (#67): the confirmation differs from the new password. */
    PASSWORD_MISMATCH,
    /** Settings (#67): showcase title over [AuthValidation.SHOWCASE_TITLE_MAX]. */
    TITLE_TOO_LONG,
}

/** A problem that belongs to no field, shown above the form. */
sealed interface FormError {
    /**
     * Login refused. One message for a wrong password and for an unknown
     * email, never attached to a field: the server deliberately does not say
     * which one is wrong (4.2), and guessing here would rebuild the
     * account-enumeration oracle it closes.
     */
    data object InvalidCredentials : FormError

    /** NetworkError: the request never got an answer. Retryable. */
    data object ServerUnreachable : FormError

    /**
     * 422 on a form the client had validated: the client and server rules
     * have drifted apart. Should never happen; if it does, AuthValidation
     * needs updating.
     */
    data object ServerRejected : FormError

    /** Anything else: a 500, a proxy page, an unexpected code. */
    data class Unexpected(val httpStatus: Int) : FormError
}
