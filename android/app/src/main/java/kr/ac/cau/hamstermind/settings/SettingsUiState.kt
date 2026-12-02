package kr.ac.cau.hamstermind.settings

import kr.ac.cau.hamstermind.auth.FieldError
import kr.ac.cau.hamstermind.auth.FormError
import kr.ac.cau.hamstermind.net.dto.MeDto
import kr.ac.cau.hamstermind.net.dto.PatchMeRequest

/**
 * The Settings screen (#67): three independent blocks, each with its own
 * fields, errors and pending flag, so a failure in one never wipes what was
 * typed in another.
 */
data class SettingsUiState(
    /** GET /me has not answered yet: the profile fields have nothing to show. */
    val loading: Boolean = true,
    /** GET /me failed; offered a retry. */
    val loadError: FormError? = null,
    /** The profile as the server last returned it: what "unchanged" means. */
    val saved: MeDto? = null,
    val profile: ProfileForm = ProfileForm(),
    val password: PasswordForm = PasswordForm(),
    val delete: DeleteForm = DeleteForm(),
)

data class ProfileForm(
    val pseudo: String = "",
    val email: String = "",
    /** Blank means "no title", sent as `null`: C shows no title row on null. */
    val title: String = "",
    val pseudoError: FieldError? = null,
    val emailError: FieldError? = null,
    val titleError: FieldError? = null,
    val error: FormError? = null,
    val isSubmitting: Boolean = false,
    /** "Saved" under the button, until the next edit. */
    val done: Boolean = false,
)

data class PasswordForm(
    val current: String = "",
    val new: String = "",
    val confirm: String = "",
    val currentError: FieldError? = null,
    val newError: FieldError? = null,
    val confirmError: FieldError? = null,
    val error: FormError? = null,
    val isSubmitting: Boolean = false,
    val done: Boolean = false,
)

data class DeleteForm(
    val dialogOpen: Boolean = false,
    val password: String = "",
    val passwordError: FieldError? = null,
    val error: FormError? = null,
    val isSubmitting: Boolean = false,
    /** 204 received and the token wiped: the screen hands over to the session. */
    val deleted: Boolean = false,
)

/**
 * What Save would send: only the fields that differ from [SettingsUiState.saved],
 * or null when nothing changed (the button is then disabled). Trimmed like on
 * Register, so a keyboard's trailing space is not a change.
 */
val SettingsUiState.profileChanges: PatchMeRequest?
    get() {
        val saved = saved ?: return null
        val pseudo = profile.pseudo.trim().takeIf { it != saved.pseudo }
        val email = profile.email.trim().takeIf { it != saved.email }
        val title = profile.title.trim()
        val titleUpdate = when {
            title == (saved.showcaseTitle ?: "") -> null
            title.isEmpty() -> PatchMeRequest.TitleUpdate.Clear
            else -> PatchMeRequest.TitleUpdate.Set(title)
        }
        if (pseudo == null && email == null && titleUpdate == null) return null
        return PatchMeRequest(pseudo = pseudo, email = email, showcaseTitle = titleUpdate)
    }
