package kr.ac.cau.hamstermind.auth

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import kr.ac.cau.hamstermind.net.ApiErrorCode
import kr.ac.cau.hamstermind.net.ApiResult
import kr.ac.cau.hamstermind.net.dto.UserDto
import kr.ac.cau.hamstermind.ui.theme.HamstermindTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The screen against a fake repository: every error case, no server needed. */
@RunWith(AndroidJUnit4::class)
class RegisterScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private class FakeAuth : AuthRepository {
        var calls = 0
        var next: ApiResult<UserDto> = ApiResult.Success(UserDto("id", "gauthier", "a@b.com"))
        var gate: CompletableDeferred<Unit>? = null

        override suspend fun register(email: String, pseudo: String, password: String): ApiResult<UserDto> {
            calls++
            gate?.await()
            return next
        }

        override suspend fun login(email: String, password: String): ApiResult<UserDto> =
            error("not used on the Register screen")
    }

    private val auth = FakeAuth()
    private var registered = 0

    private fun show() {
        // Built outside setContent: a ViewModel constructed inside a
        // composable is rebuilt on every recomposition, losing its state.
        val viewModel = RegisterViewModel(auth)
        compose.setContent {
            HamstermindTheme {
                RegisterRoute(
                    onRegistered = { registered++ },
                    onGoToLogin = {},
                    viewModel = viewModel,
                )
            }
        }
    }

    private fun fillAndSubmit(email: String = "a@b.com", pseudo: String = "gauthier", password: String = "password") {
        compose.onNodeWithTag(RegisterTags.EMAIL).performTextInput(email)
        compose.onNodeWithTag(RegisterTags.PSEUDO).performTextInput(pseudo)
        compose.onNodeWithTag(RegisterTags.PASSWORD).performTextInput(password)
        compose.onNodeWithTag(RegisterTags.SUBMIT).performClick()
    }

    private val inError = SemanticsMatcher.keyIsDefined(SemanticsProperties.Error)
    private val notInError = SemanticsMatcher.keyNotDefined(SemanticsProperties.Error)

    @Test
    fun invalidEmailIsFlaggedWithNoCall() {
        show()
        fillAndSubmit(email = "not-an-email")
        compose.onNodeWithText("Enter a valid email address").assertIsDisplayed()
        compose.onNodeWithTag(RegisterTags.EMAIL).assert(inError)
        assertEquals(0, auth.calls)
    }

    @Test
    fun shortPasswordIsFlaggedWithNoCall() {
        show()
        fillAndSubmit(password = "abc")
        compose.onNodeWithTag(RegisterTags.PASSWORD).assert(inError)
        assertEquals(0, auth.calls)
    }

    @Test
    fun emailTakenFlagsOnlyTheEmailField() {
        auth.next = ApiResult.ApiError(ApiErrorCode.EMAIL_TAKEN, "x", 409)
        show()
        fillAndSubmit()
        compose.onNodeWithText("This email is already in use").assertIsDisplayed()
        compose.onNodeWithTag(RegisterTags.EMAIL).assert(inError)
        compose.onNodeWithTag(RegisterTags.PSEUDO).assert(notInError)
        compose.onNodeWithTag(RegisterTags.PASSWORD).assert(notInError)
    }

    @Test
    fun pseudoTakenFlagsOnlyThePseudoField() {
        auth.next = ApiResult.ApiError(ApiErrorCode.PSEUDO_TAKEN, "x", 409)
        show()
        fillAndSubmit()
        compose.onNodeWithText("This pseudo is already taken").assertIsDisplayed()
        compose.onNodeWithTag(RegisterTags.PSEUDO).assert(inError)
        compose.onNodeWithTag(RegisterTags.EMAIL).assert(notInError)
    }

    @Test
    fun networkErrorShowsServerUnreachableAndRetries() {
        auth.next = ApiResult.NetworkError(IOException("down"))
        show()
        fillAndSubmit()
        compose.onNodeWithText("Server unreachable", substring = true).assertIsDisplayed()

        auth.next = ApiResult.Success(UserDto("id", "gauthier", "a@b.com"))
        compose.onNodeWithText("Retry").performClick()
        compose.waitForIdle()
        assertEquals(2, auth.calls)
        assertEquals(1, registered)
    }

    @Test
    fun doubleTapSendsOneRequest() {
        auth.gate = CompletableDeferred()
        show()
        fillAndSubmit()
        compose.onNodeWithTag(RegisterTags.SUBMIT).assertIsNotEnabled()
        // A disabled button ignores clicks; this checks it really is disabled
        // and the ViewModel guard holds too.
        compose.onNodeWithTag(RegisterTags.SUBMIT).performClick()
        auth.gate!!.complete(Unit)
        compose.waitForIdle()
        assertEquals(1, auth.calls)
        assertEquals(1, registered)
    }

    @Test
    fun successNavigatesOnce() {
        show()
        fillAndSubmit()
        compose.waitForIdle()
        assertEquals(1, registered)
        assertTrue(auth.calls == 1)
    }
}
