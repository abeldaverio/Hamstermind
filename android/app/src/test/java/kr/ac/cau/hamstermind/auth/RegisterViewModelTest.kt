package kr.ac.cau.hamstermind.auth

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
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
class RegisterViewModelTest {

    /** Records every call; answers with [next], or suspends until [gate] completes. */
    private class FakeAuth : AuthRepository {
        val calls = mutableListOf<Triple<String, String, String>>()
        var next: ApiResult<UserDto> = ApiResult.Success(UserDto("id", "gauthier", "a@b.com"))
        var gate: CompletableDeferred<Unit>? = null

        override suspend fun register(email: String, pseudo: String, password: String): ApiResult<UserDto> {
            calls += Triple(email, pseudo, password)
            gate?.await()
            return next
        }

        override suspend fun login(email: String, password: String): ApiResult<UserDto> =
            error("not used on the Register screen")
    }

    private val auth = FakeAuth()
    private lateinit var vm: RegisterViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        vm = RegisterViewModel(auth)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun fill(email: String = "a@b.com", pseudo: String = "gauthier", password: String = "password") {
        vm.onEmailChange(email)
        vm.onPseudoChange(pseudo)
        vm.onPasswordChange(password)
    }

    @Test
    fun `an invalid email is caught with no call`() {
        fill(email = "not-an-email")
        vm.submit()
        assertEquals(FieldError.EMAIL_INVALID, vm.state.value.emailError)
        assertTrue(auth.calls.isEmpty())
    }

    @Test
    fun `a 3-character password is caught with no call`() {
        fill(password = "abc")
        vm.submit()
        assertEquals(FieldError.PASSWORD_TOO_SHORT, vm.state.value.passwordError)
        assertTrue(auth.calls.isEmpty())
    }

    @Test
    fun `every invalid field is flagged at once`() {
        fill(email = "", pseudo = "x", password = "")
        vm.submit()
        with(vm.state.value) {
            assertEquals(FieldError.REQUIRED, emailError)
            assertEquals(FieldError.PSEUDO_LENGTH, pseudoError)
            assertEquals(FieldError.REQUIRED, passwordError)
        }
    }

    @Test
    fun `email and pseudo are trimmed, the password is not`() {
        fill(email = " a@b.com ", pseudo = "gauthier ", password = " password ")
        vm.submit()
        assertEquals(Triple("a@b.com", "gauthier", " password "), auth.calls.single())
    }

    @Test
    fun `success flags registered and forgets the password`() {
        fill()
        vm.submit()
        assertTrue(vm.state.value.registered)
        assertEquals("", vm.state.value.password)

        vm.onRegisteredHandled()
        assertFalse(vm.state.value.registered)
    }

    @Test
    fun `EMAIL_TAKEN lands under the email field only`() {
        auth.next = ApiResult.ApiError(ApiErrorCode.EMAIL_TAKEN, "x", 409)
        fill()
        vm.submit()
        with(vm.state.value) {
            assertEquals(FieldError.EMAIL_TAKEN, emailError)
            assertNull(pseudoError)
            assertNull(passwordError)
            assertNull(formError)
            assertFalse(isSubmitting)
        }
    }

    @Test
    fun `PSEUDO_TAKEN lands under the pseudo field only`() {
        auth.next = ApiResult.ApiError(ApiErrorCode.PSEUDO_TAKEN, "x", 409)
        fill()
        vm.submit()
        with(vm.state.value) {
            assertEquals(FieldError.PSEUDO_TAKEN, pseudoError)
            assertNull(emailError)
            assertNull(formError)
        }
    }

    @Test
    fun `VALIDATION_ERROR, a network error and anything else are form errors`() {
        fill()
        auth.next = ApiResult.ApiError(ApiErrorCode.VALIDATION_ERROR, "x", 422)
        vm.submit()
        assertEquals(FormError.ServerRejected, vm.state.value.formError)

        auth.next = ApiResult.NetworkError(IOException("down"))
        vm.submit()
        assertEquals(FormError.ServerUnreachable, vm.state.value.formError)

        auth.next = ApiResult.ApiError(ApiErrorCode.UNKNOWN, "x", 502)
        vm.submit()
        assertEquals(FormError.Unexpected(502), vm.state.value.formError)
        assertFalse(vm.state.value.registered)
    }

    @Test
    fun `a double tap sends one request`() = runTest {
        auth.gate = CompletableDeferred()
        fill()
        vm.submit()
        assertTrue(vm.state.value.isSubmitting)
        vm.submit()
        vm.submit()
        auth.gate!!.complete(Unit)

        assertEquals(1, auth.calls.size)
        assertFalse(vm.state.value.isSubmitting)
    }

    @Test
    fun `editing a field clears its error and the form error`() {
        auth.next = ApiResult.ApiError(ApiErrorCode.EMAIL_TAKEN, "x", 409)
        fill()
        vm.submit()
        vm.onEmailChange("other@b.com")
        assertNull(vm.state.value.emailError)

        auth.next = ApiResult.NetworkError(IOException("down"))
        vm.submit()
        vm.onPseudoChange("someone")
        assertNull(vm.state.value.formError)
    }
}
