package kr.ac.cau.hamstermind.auth

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import kr.ac.cau.hamstermind.HamstermindApp
import kr.ac.cau.hamstermind.MainActivity
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.rules.RuleChain
import kr.ac.cau.hamstermind.ClearSessionRule
import kr.ac.cau.hamstermind.apiIsUp
import kr.ac.cau.hamstermind.waitForText as waitForScreenText
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The real app against the mock on the host (`cd api && MOCK=1 npm run dev`),
 * whose login accepts any email with password `password`. Skipped when the API
 * is not running.
 */
@RunWith(AndroidJUnit4::class)
class LoginEndToEndTest {

    val compose = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(ClearSessionRule()).around(compose)

    private val app = ApplicationProvider.getApplicationContext<HamstermindApp>()

    @Before
    fun requireApi() {
        assumeTrue("API not running on the host", apiIsUp())
        compose.waitForScreenText("Log in to your account")
    }

    private fun logIn(email: String, password: String) {
        compose.onNodeWithTag(LoginTags.EMAIL).performTextInput(email)
        compose.onNodeWithTag(LoginTags.PASSWORD).performTextInput(password)
        compose.onNodeWithTag(LoginTags.SUBMIT).performClick()
    }

    private fun waitForText(text: String) = compose.waitUntil(5000) {
        compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    @Test
    fun wrongPasswordShowsTheGeneralMessage() {
        logIn("a@b.com", "wrong-password")
        waitForText("Incorrect email or password")
        assertNull(app.tokens.get())
        // The 401 of POST /auth/login is the Login screen's, not a session expiry.
        compose.onNodeWithText("Session expired", substring = true).assertDoesNotExist()
    }

    @Test
    fun validLoginStoresTheTokenAndMovesOn() {
        logIn("a@b.com", "password")
        waitForText("Open a booster")
        assertNotNull(app.tokens.get())
        app.tokens.clear()
    }

    @Test
    fun loginAndRegisterSwapWithoutStacking() {
        repeat(5) {
            compose.onNodeWithText("No account yet? Create one").performClick()
            compose.onNodeWithText("Already have an account? Log in").performClick()
        }
        compose.onNodeWithText("Log in to your account").assertExists()
        // One back press leaves the app: nothing was stacked behind Login.
        // The reference is taken first: the rule cannot reach a destroyed activity.
        val activity = compose.activity
        Espresso.pressBackUnconditionally()
        compose.waitForIdle()
        assertTrue(activity.isFinishing || activity.isDestroyed)
    }
}
