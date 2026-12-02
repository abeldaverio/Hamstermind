package kr.ac.cau.hamstermind.auth

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kr.ac.cau.hamstermind.net.ApiErrorCode
import kr.ac.cau.hamstermind.net.ApiResult
import kr.ac.cau.hamstermind.net.dto.UserDto
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LoginViewModelTest {

    private class FakeAuth : AuthRepository {
        val calls = mutableListOf<Pair<String, String>>()
        var next: ApiResult<UserDto> = ApiResult.Success(UserDto("id", "gauthier", "a@b.com"))
        var gate: CompletableDeferred<Unit>? = null

        override suspend fun login(email: String, password: String): ApiResult<UserDto> {
            calls += email to password
            gate?.await()
            return next
        }

        override suspend fun register(email: String, pseudo: String, password: String): ApiResult<UserDto> =
            error("not used on the Login screen")
    }

    private val auth = FakeAuth()
    private lateinit var vm: LoginViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        vm = LoginViewModel(auth)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun fill(email: String = "a@b.com", password: String = "password") {
        vm.onEmailChange(email)
        vm.onPasswordChange(password)
    }

    @Test
    fun `starts empty, password included`() {
        assertEquals(LoginUiState(), vm.state.value)
    }

    @Test
    fun `an empty field is rejected with no call`() {
        fill(email = "", password = "")
        vm.submit()
        assertEquals(FieldError.REQUIRED, vm.state.value.emailError)
        assertEquals(FieldError.REQUIRED, vm.state.value.passwordError)
        assertTrue(auth.calls.isEmpty())
    }

    @Test
    fun `no format or length check on login`() {
        fill(email = "legacy-without-at", password = "abc")
        vm.submit()
        assertEquals(1, auth.calls.size)
    }

    @Test
    fun `wrong credentials are a form error, never a field error`() {
        auth.next = ApiResult.ApiError(ApiErrorCode.INVALID_CREDENTIALS, "x", 401)
        fill()
        vm.submit()
        with(vm.state.value) {
            assertEquals(FormError.InvalidCredentials, formError)
            assertNull(emailError)
            assertNull(passwordError)
            assertFalse(isSubmitting)
        }
    }

    @Test
    fun `a malformed email rejected by the server reads as wrong credentials too`() {
        auth.next = ApiResult.ApiError(ApiErrorCode.VALIDATION_ERROR, "x", 422)
        fill(email = "no-at-sign")
        vm.submit()
        assertEquals(FormError.InvalidCredentials, vm.state.value.formError)
        assertNull(vm.state.value.emailError)
    }

    @Test
    fun `network error and unexpected errors`() {
        fill()
        auth.next = ApiResult.NetworkError(IOException("down"))
        vm.submit()
        assertEquals(FormError.ServerUnreachable, vm.state.value.formError)

        auth.next = ApiResult.ApiError(ApiErrorCode.INTERNAL_ERROR, "x", 500)
        vm.submit()
        assertEquals(FormError.Unexpected(500), vm.state.value.formError)
    }

    @Test
    fun `email trimmed, password as typed`() {
        fill(email = " a@b.com ", password = " pass ")
        vm.submit()
        assertEquals("a@b.com" to " pass ", auth.calls.single())
    }

    @Test
    fun `success flags loggedIn and forgets the password`() {
        fill()
        vm.submit()
        assertTrue(vm.state.value.loggedIn)
        assertEquals("", vm.state.value.password)
        vm.onLoggedInHandled()
        assertFalse(vm.state.value.loggedIn)
    }

    @Test
    fun `a double tap sends one request`() {
        auth.gate = CompletableDeferred()
        fill()
        vm.submit()
        vm.submit()
        auth.gate!!.complete(Unit)
        assertEquals(1, auth.calls.size)
    }
}
