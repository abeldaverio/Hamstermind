package kr.ac.cau.hamstermind.settings

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kr.ac.cau.hamstermind.auth.FieldError
import kr.ac.cau.hamstermind.auth.FormError
import kr.ac.cau.hamstermind.net.ApiErrorCode
import kr.ac.cau.hamstermind.net.ApiResult
import kr.ac.cau.hamstermind.net.dto.ByRarityDto
import kr.ac.cau.hamstermind.net.dto.CompletionDto
import kr.ac.cau.hamstermind.net.dto.MeDto
import kr.ac.cau.hamstermind.net.dto.PatchMeRequest
import kr.ac.cau.hamstermind.net.dto.PatchMeRequest.TitleUpdate
import kr.ac.cau.hamstermind.net.dto.RarityProgressDto
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private fun me(pseudo: String = "gauthier", email: String = "a@b.com", title: String? = "My legendaries"): MeDto {
        val p = RarityProgressDto(0, 0)
        return MeDto("id", pseudo, email, 3, 412, title, CompletionDto(0, 280, 0.0, ByRarityDto(p, p, p, p)))
    }

    private inner class FakeAccount : AccountRepository {
        var loadResult: ApiResult<MeDto> = ApiResult.Success(me())
        val patches = mutableListOf<PatchMeRequest>()
        /** Echoes the patch back, like the server, lowercasing the pseudo. */
        var patchResult: ((PatchMeRequest) -> ApiResult<MeDto>)? = null
        val deletes = mutableListOf<String>()
        var deleteResult: ApiResult<Unit> = ApiResult.Success(Unit)
        var gate: CompletableDeferred<Unit>? = null

        override suspend fun loadMe() = loadResult

        override suspend fun updateMe(body: PatchMeRequest): ApiResult<MeDto> {
            patches += body
            gate?.await()
            patchResult?.let { return it(body) }
            val base = (loadResult as ApiResult.Success).data
            return ApiResult.Success(
                base.copy(
                    pseudo = body.pseudo?.lowercase() ?: base.pseudo,
                    email = body.email ?: base.email,
                    showcaseTitle = when (val t = body.showcaseTitle) {
                        null -> base.showcaseTitle
                        is TitleUpdate.Set -> t.title
                        TitleUpdate.Clear -> null
                    },
                ),
            )
        }

        override suspend fun deleteAccount(password: String): ApiResult<Unit> {
            deletes += password
            gate?.await()
            return deleteResult
        }
    }

    private val account = FakeAccount()
    private lateinit var vm: SettingsViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        vm = SettingsViewModel(account)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val state get() = vm.state.value

    private fun error(code: ApiErrorCode, status: Int) = ApiResult.ApiError(code, "server text, never shown", status)

    // --- loading ------------------------------------------------------------

    @Test
    fun `the form starts from the server's profile, nothing to save`() {
        assertFalse(state.loading)
        assertEquals(ProfileForm(pseudo = "gauthier", email = "a@b.com", title = "My legendaries"), state.profile)
        assertNull(state.profileChanges)
    }

    @Test
    fun `a failed load offers a retry, which loads again`() {
        account.loadResult = ApiResult.NetworkError(IOException())
        vm = SettingsViewModel(account)
        assertEquals(FormError.ServerUnreachable, state.loadError)

        account.loadResult = ApiResult.Success(me())
        vm.load()
        assertNull(state.loadError)
        assertEquals("gauthier", state.profile.pseudo)
    }

    // --- profile ------------------------------------------------------------

    @Test
    fun `only the changed fields are sent`() {
        vm.onPseudoChange("Gauthier2 ")
        vm.saveProfile()
        assertEquals(listOf(PatchMeRequest(pseudo = "Gauthier2")), account.patches)
    }

    @Test
    fun `the fields take the server's values back after a save`() {
        vm.onPseudoChange("Gauthier2")
        vm.saveProfile()
        assertEquals("gauthier2", state.profile.pseudo)
        assertEquals("gauthier2", state.saved?.pseudo)
        assertTrue(state.profile.done)
        assertNull(state.profileChanges)
    }

    @Test
    fun `an emptied title is sent as a clear, a new one as a set`() {
        vm.onTitleChange("   ")
        vm.saveProfile()
        assertEquals(TitleUpdate.Clear, account.patches.last().showcaseTitle)
        assertEquals("", state.profile.title)

        vm.onTitleChange("Best of")
        vm.saveProfile()
        assertEquals(TitleUpdate.Set("Best of"), account.patches.last().showcaseTitle)
    }

    @Test
    fun `nothing changed, nothing sent`() {
        vm.onPseudoChange("gauthier")
        vm.onTitleChange(" My legendaries ")
        vm.saveProfile()
        assertTrue(account.patches.isEmpty())
    }

    @Test
    fun `a taken pseudo is an error under the pseudo, the typed value kept`() {
        account.patchResult = { error(ApiErrorCode.PSEUDO_TAKEN, 409) }
        vm.onPseudoChange("taken")
        vm.saveProfile()
        with(state.profile) {
            assertEquals(FieldError.PSEUDO_TAKEN, pseudoError)
            assertEquals("taken", pseudo)
            assertNull(error)
            assertFalse(isSubmitting)
        }
    }

    @Test
    fun `a taken email is an error under the email`() {
        account.patchResult = { error(ApiErrorCode.EMAIL_TAKEN, 409) }
        vm.onEmailChange("taken@example.com")
        vm.saveProfile()
        assertEquals(FieldError.EMAIL_TAKEN, state.profile.emailError)
    }

    @Test
    fun `an invalid pseudo is caught before any call`() {
        vm.onPseudoChange("a b")
        vm.saveProfile()
        assertEquals(FieldError.PSEUDO_CHARACTERS, state.profile.pseudoError)
        assertTrue(account.patches.isEmpty())
    }

    @Test
    fun `a title over 128 characters is caught before any call`() {
        vm.onTitleChange("x".repeat(129))
        vm.saveProfile()
        assertEquals(FieldError.TITLE_TOO_LONG, state.profile.titleError)
        assertTrue(account.patches.isEmpty())

        vm.onTitleChange("x".repeat(128))
        vm.saveProfile()
        assertEquals(1, account.patches.size)
    }

    @Test
    fun `an untouched legacy pseudo does not block a title change`() {
        account.loadResult = ApiResult.Success(me(pseudo = "old pseudo with spaces"))
        vm = SettingsViewModel(account)
        vm.onTitleChange("New title")
        vm.saveProfile()
        assertEquals(listOf(PatchMeRequest(showcaseTitle = TitleUpdate.Set("New title"))), account.patches)
    }

    @Test
    fun `a validation error or a lost connection is shown above the block`() {
        account.patchResult = { error(ApiErrorCode.VALIDATION_ERROR, 422) }
        vm.onPseudoChange("gauthier2")
        vm.saveProfile()
        assertEquals(FormError.ServerRejected, state.profile.error)

        account.patchResult = { ApiResult.NetworkError(IOException()) }
        vm.saveProfile()
        assertEquals(FormError.ServerUnreachable, state.profile.error)
    }

    @Test
    fun `a double tap on save sends one request`() {
        account.gate = CompletableDeferred()
        vm.onPseudoChange("gauthier2")
        vm.saveProfile()
        vm.saveProfile()
        assertEquals(1, account.patches.size)
        account.gate!!.complete(Unit)
        assertFalse(state.profile.isSubmitting)
    }

    // --- password -----------------------------------------------------------

    private fun fillPassword(current: String = "password", new: String = "new-password", confirm: String = new) {
        vm.onCurrentPasswordChange(current)
        vm.onNewPasswordChange(new)
        vm.onConfirmPasswordChange(confirm)
    }

    @Test
    fun `a password change sends both passwords as typed, then empties the fields`() {
        fillPassword(current = " password ", new = "new password ")
        vm.changePassword()
        assertEquals(
            listOf(PatchMeRequest(currentPassword = " password ", newPassword = "new password ")),
            account.patches,
        )
        assertEquals(PasswordForm(done = true), state.password)
    }

    @Test
    fun `a mismatched confirmation is caught before any call`() {
        fillPassword(new = "new-password", confirm = "new-passwork")
        vm.changePassword()
        assertEquals(FieldError.PASSWORD_MISMATCH, state.password.confirmError)
        assertTrue(account.patches.isEmpty())
    }

    @Test
    fun `the new password follows the registration rules`() {
        fillPassword(new = "short")
        vm.changePassword()
        assertEquals(FieldError.PASSWORD_TOO_SHORT, state.password.newError)
        assertTrue(account.patches.isEmpty())
    }

    @Test
    fun `empty fields are required`() {
        vm.changePassword()
        with(state.password) {
            assertEquals(FieldError.REQUIRED, currentError)
            assertEquals(FieldError.REQUIRED, newError)
            assertEquals(FieldError.REQUIRED, confirmError)
        }
    }

    @Test
    fun `a wrong current password is an error under that field, nothing else lost`() {
        account.patchResult = { error(ApiErrorCode.INVALID_CREDENTIALS, 401) }
        fillPassword(current = "wrong")
        vm.changePassword()
        with(state.password) {
            assertEquals(FieldError.WRONG_PASSWORD, currentError)
            assertEquals("new-password", new)
            assertEquals("new-password", confirm)
            assertFalse(done)
        }
    }

    @Test
    fun `the password block does not touch the profile block`() {
        vm.onPseudoChange("half-typed")
        fillPassword()
        vm.changePassword()
        assertEquals("half-typed", state.profile.pseudo)
    }

    // --- delete -------------------------------------------------------------

    @Test
    fun `deleting needs the dialog and a password`() {
        vm.confirmDelete()
        assertTrue(account.deletes.isEmpty())

        vm.openDeleteDialog()
        vm.confirmDelete()
        assertEquals(FieldError.REQUIRED, state.delete.passwordError)
        assertTrue(account.deletes.isEmpty())
    }

    @Test
    fun `a correct password deletes the account`() {
        vm.openDeleteDialog()
        vm.onDeletePasswordChange("password")
        vm.confirmDelete()
        assertEquals(listOf("password"), account.deletes)
        assertTrue(state.delete.deleted)
        assertEquals("", state.delete.password)
    }

    @Test
    fun `a wrong password keeps the dialog open with an error under the field`() {
        account.deleteResult = error(ApiErrorCode.INVALID_CREDENTIALS, 401)
        vm.openDeleteDialog()
        vm.onDeletePasswordChange("wrong")
        vm.confirmDelete()
        with(state.delete) {
            assertTrue(dialogOpen)
            assertFalse(deleted)
            assertEquals(FieldError.WRONG_PASSWORD, passwordError)
        }
    }

    @Test
    fun `the dialog cannot be closed while the delete is in flight`() {
        account.gate = CompletableDeferred()
        vm.openDeleteDialog()
        vm.onDeletePasswordChange("password")
        vm.confirmDelete()
        vm.closeDeleteDialog()
        vm.confirmDelete()
        assertTrue(state.delete.dialogOpen)
        assertEquals(1, account.deletes.size)

        account.gate!!.complete(Unit)
        assertTrue(state.delete.deleted)
    }

    @Test
    fun `closing the dialog forgets the password`() {
        vm.openDeleteDialog()
        vm.onDeletePasswordChange("password")
        vm.closeDeleteDialog()
        vm.openDeleteDialog()
        assertEquals("", state.delete.password)
    }
}
