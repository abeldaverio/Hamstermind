package kr.ac.cau.hamstermind.auth

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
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
    val enabled = !state.isSubmitting

    AuthPage(subtitle = R.string.register_title, modifier = modifier) {
        state.formError?.let { FormErrorBlock(it, onRetry = onSubmit, retryEnabled = enabled) }

        EmailField(
            value = state.email,
            onValueChange = onEmailChange,
            error = state.emailError,
            enabled = enabled,
            testTag = RegisterTags.EMAIL,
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

        PasswordField(
            value = state.password,
            onValueChange = onPasswordChange,
            error = state.passwordError,
            supportingText = R.string.register_password_hint,
            enabled = enabled,
            onDone = onSubmit,
            contentType = ContentType.NewPassword,
            testTag = RegisterTags.PASSWORD,
        )

        SubmitButton(
            text = R.string.register_submit,
            isSubmitting = state.isSubmitting,
            onClick = onSubmit,
            testTag = RegisterTags.SUBMIT,
        )

        SwitchScreenLink(text = R.string.register_go_to_login, enabled = enabled, onClick = onGoToLogin)
    }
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
