package kr.ac.cau.hamstermind.auth

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kr.ac.cau.hamstermind.R
import kr.ac.cau.hamstermind.ui.theme.HamstermindTheme

/** Test tags, shared with the instrumented tests. */
object RegisterTags {
    const val EMAIL = "register_email"
    const val PSEUDO = "register_pseudo"
    const val PASSWORD = "register_password"
    const val SUBMIT = "register_submit"
}

/**
 * The Register screen wired to its ViewModel. [onRegistered] runs once the
 * account exists and the token is stored; navigation itself is #31's.
 */
@Composable
fun RegisterRoute(
    onRegistered: () -> Unit,
    onGoToLogin: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RegisterViewModel = viewModel(factory = RegisterViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(state.registered) {
        if (state.registered) {
            viewModel.onRegisteredHandled()
            onRegistered()
        }
    }

    RegisterScreen(
        state = state,
        onEmailChange = viewModel::onEmailChange,
        onPseudoChange = viewModel::onPseudoChange,
        onPasswordChange = viewModel::onPasswordChange,
        onSubmit = viewModel::submit,
        onGoToLogin = onGoToLogin,
        modifier = modifier,
    )
}

/** Stateless: everything comes from [state], so it previews and tests without a ViewModel. */
@Composable
fun RegisterScreen(
    state: RegisterUiState,
    onEmailChange: (String) -> Unit,
    onPseudoChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onGoToLogin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // UI-only, so rememberSaveable rather than the ViewModel: it survives a
    // rotation and nothing else needs to know.
    var passwordVisible by rememberSaveable { mutableStateOf(false) }
    val enabled = !state.isSubmitting

    Column(
        modifier = modifier
            .fillMaxSize()
            // imePadding before verticalScroll: the scrollable area shrinks
            // above the keyboard, so the focused field and the button can
            // still be scrolled into view on a small screen.
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineMedium,
        )
        Text(
            text = stringResource(R.string.register_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(4.dp))

        state.formError?.let { FormErrorBlock(it, onRetry = onSubmit, retryEnabled = enabled) }

        OutlinedTextField(
            value = state.email,
            onValueChange = onEmailChange,
            label = { Text(stringResource(R.string.register_email)) },
            isError = state.emailError != null,
            supportingText = state.emailError?.let { { Text(stringResource(it.message())) } },
            singleLine = true,
            enabled = enabled,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Email,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Next,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(RegisterTags.EMAIL)
                .semantics { contentType = ContentType.EmailAddress },
        )

        OutlinedTextField(
            value = state.pseudo,
            onValueChange = onPseudoChange,
            label = { Text(stringResource(R.string.register_pseudo)) },
            isError = state.pseudoError != null,
            supportingText = {
                Text(stringResource(state.pseudoError?.message() ?: R.string.register_pseudo_hint))
            },
            singleLine = true,
            enabled = enabled,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Next,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(RegisterTags.PSEUDO)
                .semantics { contentType = ContentType.NewUsername },
        )

        OutlinedTextField(
            value = state.password,
            onValueChange = onPasswordChange,
            label = { Text(stringResource(R.string.register_password)) },
            isError = state.passwordError != null,
            supportingText = {
                Text(stringResource(state.passwordError?.message() ?: R.string.register_password_hint))
            },
            singleLine = true,
            enabled = enabled,
            visualTransformation =
                if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                // A text toggle rather than an eye icon: the eye lives in
                // material-icons-extended, a multi-megabyte dependency for
                // one glyph.
                TextButton(onClick = { passwordVisible = !passwordVisible }) {
                    Text(
                        stringResource(
                            if (passwordVisible) R.string.password_hide else R.string.password_show,
                        ),
                    )
                }
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { onSubmit() }),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(RegisterTags.PASSWORD)
                .semantics { contentType = ContentType.NewPassword },
        )

        Button(
            onClick = onSubmit,
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(RegisterTags.SUBMIT),
        ) {
            if (state.isSubmitting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                )
            } else {
                Text(stringResource(R.string.register_submit))
            }
        }

        TextButton(
            onClick = onGoToLogin,
            enabled = enabled,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        ) {
            Text(stringResource(R.string.register_go_to_login))
        }
    }
}

@Composable
private fun FormErrorBlock(error: FormError, onRetry: () -> Unit, retryEnabled: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = when (error) {
                FormError.ServerUnreachable -> stringResource(R.string.error_server_unreachable)
                FormError.ServerRejected -> stringResource(R.string.error_server_rejected)
                is FormError.Unexpected -> stringResource(R.string.error_unexpected, error.httpStatus)
            },
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        // Only a network failure is worth retrying as is; the other two need
        // the user to change something first.
        if (error == FormError.ServerUnreachable) {
            TextButton(onClick = onRetry, enabled = retryEnabled) {
                Text(stringResource(R.string.action_retry))
            }
        }
    }
}

@StringRes
internal fun FieldError.message(): Int = when (this) {
    FieldError.REQUIRED -> R.string.error_required
    FieldError.EMAIL_INVALID -> R.string.error_email_invalid
    FieldError.EMAIL_TOO_LONG -> R.string.error_email_too_long
    FieldError.EMAIL_TAKEN -> R.string.error_email_taken
    FieldError.PSEUDO_LENGTH -> R.string.error_pseudo_length
    FieldError.PSEUDO_CHARACTERS -> R.string.error_pseudo_characters
    FieldError.PSEUDO_TAKEN -> R.string.error_pseudo_taken
    FieldError.PASSWORD_TOO_SHORT -> R.string.error_password_too_short
    FieldError.PASSWORD_TOO_LONG -> R.string.error_password_too_long
}

@Preview(showBackground = true, name = "Errors")
@Composable
private fun RegisterScreenErrorsPreview() {
    HamstermindTheme {
        RegisterScreen(
            state = RegisterUiState(
                email = "taken@example.com",
                pseudo = "ab",
                password = "short",
                emailError = FieldError.EMAIL_TAKEN,
                pseudoError = FieldError.PSEUDO_LENGTH,
                formError = FormError.ServerUnreachable,
            ),
            onEmailChange = {}, onPseudoChange = {}, onPasswordChange = {},
            onSubmit = {}, onGoToLogin = {},
        )
    }
}

@Preview(showBackground = true, name = "Submitting")
@Composable
private fun RegisterScreenSubmittingPreview() {
    HamstermindTheme {
        RegisterScreen(
            state = RegisterUiState(email = "a@b.com", pseudo = "gauthier", password = "password", isSubmitting = true),
            onEmailChange = {}, onPseudoChange = {}, onPasswordChange = {},
            onSubmit = {}, onGoToLogin = {},
        )
    }
}
