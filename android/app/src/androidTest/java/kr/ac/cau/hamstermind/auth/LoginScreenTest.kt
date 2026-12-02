package kr.ac.cau.hamstermind.auth

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.IOException
import kr.ac.cau.hamstermind.net.ApiErrorCode
import kr.ac.cau.hamstermind.net.ApiResult
import kr.ac.cau.hamstermind.net.dto.UserDto
import kr.ac.cau.hamstermind.ui.theme.HamstermindTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LoginScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private class FakeAuth : AuthRepository {
        var calls = 0
        var next: ApiResult<UserDto> = ApiResult.Success(UserDto("id", "gauthier", "a@b.com"))

        override suspend fun login(email: String, password: String): ApiResult<UserDto> {
            calls++
            return next
        }

        override suspend fun register(email: String, pseudo: String, password: String): ApiResult<UserDto> =
            error("not used on the Login screen")
    }

    private val auth = FakeAuth()
    private var loggedIn = 0

    private fun show() {
        val viewModel = LoginViewModel(auth)
        compose.setContent {
            HamstermindTheme {
                LoginRoute(onLoggedIn = { loggedIn++ }, onGoToRegister = {}, viewModel = viewModel)
            }
        }
    }

    private fun fillAndSubmit(email: String, password: String) {
        if (email.isNotEmpty()) compose.onNodeWithTag(LoginTags.EMAIL).performTextInput(email)
        if (password.isNotEmpty()) compose.onNodeWithTag(LoginTags.PASSWORD).performTextInput(password)
        compose.onNodeWithTag(LoginTags.SUBMIT).performClick()
    }

    private val notInError = SemanticsMatcher.keyNotDefined(SemanticsProperties.Error)

    @Test
    fun wrongCredentialsShowOneMessageAndFlagNoField() {
        auth.next = ApiResult.ApiError(ApiErrorCode.INVALID_CREDENTIALS, "x", 401)
        show()
        fillAndSubmit("a@b.com", "wrong")
        compose.onNodeWithText("Incorrect email or password").assertIsDisplayed()
        compose.onNodeWithTag(LoginTags.EMAIL).assert(notInError)
        compose.onNodeWithTag(LoginTags.PASSWORD).assert(notInError)
    }

    @Test
    fun emptyFieldsAreRejectedWithNoCall() {
        show()
        fillAndSubmit("", "")
        compose.onNodeWithTag(LoginTags.EMAIL).assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error))
        assertEquals(0, auth.calls)
    }

    @Test
    fun passwordIsMaskedByDefault() {
        show()
        compose.onNodeWithTag(LoginTags.PASSWORD).performTextInput("secret123")
        // Compose marks a masked field with the Password semantics property
        // (its EditableText still holds the real value, so searching for the
        // text proves nothing either way).
        compose.onNodeWithTag(LoginTags.PASSWORD).assert(
            SemanticsMatcher("password masked") { node ->
                node.config.contains(SemanticsProperties.Password)
            },
        )
    }

    @Test
    fun serverUnreachableIsShown() {
        auth.next = ApiResult.NetworkError(IOException("down"))
        show()
        fillAndSubmit("a@b.com", "password")
        compose.onNodeWithText("Server unreachable", substring = true).assertIsDisplayed()
        assertEquals(0, loggedIn)
    }

    @Test
    fun successNavigates() {
        show()
        fillAndSubmit("a@b.com", "password")
        compose.waitForIdle()
        assertEquals(1, loggedIn)
    }
}
