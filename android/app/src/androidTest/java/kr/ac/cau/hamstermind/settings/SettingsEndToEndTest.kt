package kr.ac.cau.hamstermind.settings

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import kr.ac.cau.hamstermind.ClearSessionRule
import kr.ac.cau.hamstermind.MainActivity
import kr.ac.cau.hamstermind.apiIsUp
import kr.ac.cau.hamstermind.auth.LoginTags
import kr.ac.cau.hamstermind.booster.BoosterTags
import kr.ac.cau.hamstermind.net.ApiResult
import kr.ac.cau.hamstermind.net.dto.LoginRequest
import kr.ac.cau.hamstermind.net.dto.RegisterRequest
import kr.ac.cau.hamstermind.testApp
import kr.ac.cau.hamstermind.waitForText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.rules.RuleChain

/**
 * Settings (#67) against the API on the host. Each test registers its own
 * account, so they run in any order and against a database that already holds
 * earlier runs' accounts.
 *
 * Runs against the mock (`MOCK=1 npm run dev`) and the real API. Two tests need
 * the real one, since the mock keeps no state: a renamed pseudo is not what its
 * next GET /me returns, and its login only knows the password `password`.
 * They are skipped on the mock.
 */
@RunWith(AndroidJUnit4::class)
class SettingsEndToEndTest {

    private val compose = createEmptyComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(ClearSessionRule()).around(compose)

    @Before
    fun requireApi() = assumeTrue("API not running on the host", apiIsUp())

    private fun unique() = "s" + System.nanoTime().toString().takeLast(10)

    /** Registers a fresh account and stores its token, as a login would. Returns its email. */
    private fun signUp(pseudo: String = unique()): String = runBlocking {
        val email = "${unique()}@example.com"
        val result = testApp.api.register(RegisterRequest(email = email, pseudo = pseudo, password = PASSWORD))
        testApp.tokens.save((result as ApiResult.Success).data.token)
        email
    }

    /** The mock logs in any email with `password`; the real API knows no such account. */
    private fun realApi(): Boolean = runBlocking {
        testApp.api.login(LoginRequest("${unique()}@example.com", PASSWORD)) is ApiResult.ApiError
    }

    private fun launchOnSettings(): ActivityScenario<MainActivity> =
        ActivityScenario.launch(MainActivity::class.java).also {
            compose.waitForText("Open a booster")
            compose.onNodeWithTag(BoosterTags.SETTINGS).performClick()
            compose.waitForText("Delete my account")
        }

    private fun type(tag: String, text: String) = compose.onNodeWithTag(tag).performScrollTo().performTextReplacement(text)
    private fun click(tag: String) = compose.onNodeWithTag(tag).performScrollTo().performClick()

    @Test
    fun aTakenPseudoIsShownUnderTheField() {
        // Makes "taken" taken on the real API; the mock answers PSEUDO_TAKEN
        // for it anyway. Fails harmlessly if an earlier run already took it.
        runBlocking { testApp.api.register(RegisterRequest("${unique()}@example.com", "taken", PASSWORD)) }
        signUp()
        launchOnSettings().use {
            type(SettingsTags.PSEUDO, "taken")
            click(SettingsTags.SAVE)
            compose.waitForText("This pseudo is already taken")
            compose.onNodeWithText("Delete my account").assertExists()
        }
    }

    @Test
    fun aNewPseudoShowsOnTheHomeScreenWithoutARelaunch() {
        assumeTrue("needs the real API: the mock does not persist a rename", realApi())
        signUp()
        val renamed = unique()
        launchOnSettings().use {
            // Capitals on purpose: the server stores pseudos in lowercase and
            // the app must show what it stored.
            type(SettingsTags.PSEUDO, renamed.uppercase())
            click(SettingsTags.SAVE)
            compose.waitForText("Saved")
            click(SettingsTags.BACK)
            compose.waitForText("Signed in as $renamed")
        }
    }

    @Test
    fun aChangedPasswordIsTheOneThatLogsInAfterwards() {
        assumeTrue("needs the real API: the mock only knows the password 'password'", realApi())
        val email = signUp()
        launchOnSettings().use {
            type(SettingsTags.CURRENT_PASSWORD, PASSWORD)
            type(SettingsTags.NEW_PASSWORD, "brand-new-password")
            type(SettingsTags.CONFIRM_PASSWORD, "brand-new-password")
            click(SettingsTags.CHANGE_PASSWORD)
            compose.waitForText("Password changed")

            click(SettingsTags.BACK)
            compose.onNodeWithText("Log out").performClick()
            compose.waitForText("Log in to your account")

            // The old password no longer works...
            compose.onNodeWithTag(LoginTags.EMAIL).performTextReplacement(email)
            compose.onNodeWithTag(LoginTags.PASSWORD).performTextReplacement(PASSWORD)
            compose.onNodeWithTag(LoginTags.SUBMIT).performClick()
            compose.waitForText("Incorrect email or password")

            // ...the new one does.
            compose.onNodeWithTag(LoginTags.PASSWORD).performTextReplacement("brand-new-password")
            compose.onNodeWithTag(LoginTags.SUBMIT).performClick()
            compose.waitForText("Open a booster")
        }
    }

    @Test
    fun aWrongPasswordInTheDeleteDialogLeavesTheAccountAndTheUserInPlace() {
        signUp()
        launchOnSettings().use {
            click(SettingsTags.DELETE)
            // A tap on the button only opened the dialog, whose own button
            // stays disabled until a password is typed.
            compose.onNodeWithTag(SettingsTags.DELETE_CONFIRM).assertIsNotEnabled()

            compose.onNodeWithTag(SettingsTags.DELETE_PASSWORD).performTextReplacement("not-the-password")
            compose.onNodeWithTag(SettingsTags.DELETE_CONFIRM).performClick()
            compose.waitForText("Incorrect password")

            compose.onNodeWithText("Delete your account?").assertExists()
            compose.onNodeWithText("Session expired", substring = true).assertDoesNotExist()
            assertNotNull(testApp.tokens.get())
            assertTrue(runBlocking { testApp.api.getMe() } is ApiResult.Success)
        }
    }

    @Test
    fun aDeletedAccountLandsOnLoginAndStaysLoggedOut() {
        val email = signUp()
        launchOnSettings().use {
            click(SettingsTags.DELETE)
            compose.onNodeWithTag(SettingsTags.DELETE_PASSWORD).performTextReplacement(PASSWORD)
            compose.onNodeWithTag(SettingsTags.DELETE_CONFIRM).performClick()

            compose.waitForText("Log in to your account")
            assertNull(testApp.tokens.get())
            // A deletion is not an expiry: no "session expired" message, which
            // is what a request sent with the dead token would have caused.
            compose.onNodeWithText("Session expired", substring = true).assertDoesNotExist()
        }

        // A relaunch does not reopen a session.
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitForText("Log in to your account")
        }

        if (realApi()) {
            val login = runBlocking { testApp.api.login(LoginRequest(email, PASSWORD)) }
            assertEquals(401, (login as ApiResult.ApiError).httpStatus)
        }
    }

    private companion object {
        const val PASSWORD = "password"
    }
}
