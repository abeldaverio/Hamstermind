package kr.ac.cau.hamstermind.auth

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kr.ac.cau.hamstermind.R
import kr.ac.cau.hamstermind.ui.theme.HamstermindTheme

/** Test tags, shared with the instrumented tests. */
object LoginTags {
    const val EMAIL = "login_email"
    const val PASSWORD = "login_password"
    const val SUBMIT = "login_submit"
}

/** The Login screen wired to its ViewModel. [onLoggedIn] runs once the token is stored. */
@Composable
fun LoginRoute(
    onLoggedIn: () -> Unit,
    onGoToRegister: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LoginViewModel = viewModel(factory = LoginViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(state.loggedIn) {
        if (state.loggedIn) {
            viewModel.onLoggedInHandled()
            onLoggedIn()
        }
    }

    LoginScreen(
        state = state,
        onEmailChange = viewModel::onEmailChange,
        onPasswordChange = viewModel::onPasswordChange,
        onSubmit = viewModel::submit,
        onGoToRegister = onGoToRegister,
        modifier = modifier,
    )
}

@Composable
fun LoginScreen(
    state: LoginUiState,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onGoToRegister: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val enabled = !state.isSubmitting

    AuthPage(subtitle = R.string.login_title, modifier = modifier) {
        // Above the form: "incorrect email or password" is about the pair,
        // never about one field.
        state.formError?.let { FormErrorBlock(it, onRetry = onSubmit, retryEnabled = enabled) }

        EmailField(
            value = state.email,
            onValueChange = onEmailChange,
            error = state.emailError,
            enabled = enabled,
            testTag = LoginTags.EMAIL,
        )

        PasswordField(
            value = state.password,
            onValueChange = onPasswordChange,
            error = state.passwordError,
            enabled = enabled,
            onDone = onSubmit,
            // Password, not NewPassword: lets a password manager offer the
            // saved one rather than generate a new one.
            contentType = ContentType.Password,
            testTag = LoginTags.PASSWORD,
        )

        SubmitButton(
            text = R.string.login_submit,
            isSubmitting = state.isSubmitting,
            onClick = onSubmit,
            testTag = LoginTags.SUBMIT,
        )

        SwitchScreenLink(text = R.string.login_go_to_register, enabled = enabled, onClick = onGoToRegister)
    }
}

@Preview(showBackground = true, name = "Wrong credentials")
@Composable
private fun LoginScreenErrorPreview() {
    HamstermindTheme {
        LoginScreen(
            state = LoginUiState(email = "a@b.com", password = "wrong", formError = FormError.InvalidCredentials),
            onEmailChange = {}, onPasswordChange = {}, onSubmit = {}, onGoToRegister = {},
        )
    }
}
