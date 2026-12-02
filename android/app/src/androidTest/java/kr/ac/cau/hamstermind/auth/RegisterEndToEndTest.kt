package kr.ac.cau.hamstermind.auth

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.net.HttpURLConnection
import java.net.URL
import kr.ac.cau.hamstermind.BuildConfig
import kr.ac.cau.hamstermind.HamstermindApp
import kr.ac.cau.hamstermind.MainActivity
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The real app against the API on the host (`cd api && MOCK=1 npm run dev`).
 * Skipped, not failed, when the API is not running.
 */
@RunWith(AndroidJUnit4::class)
class RegisterEndToEndTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val app = ApplicationProvider.getApplicationContext<HamstermindApp>()

    @Before
    fun requireApi() {
        val up = try {
            (URL(BuildConfig.API_BASE_URL + "health").openConnection() as HttpURLConnection).run {
                connectTimeout = 2000
                readTimeout = 2000
                responseCode == 200
            }
        } catch (_: Exception) {
            false
        }
        assumeTrue("API not running on the host", up)
        app.tokens.clear()
        // The app opens on Login.
        compose.onNodeWithText("No account yet? Create one").performClick()
    }

    private fun fillAndSubmit(email: String, pseudo: String) {
        compose.onNodeWithTag(RegisterTags.EMAIL).performTextInput(email)
        compose.onNodeWithTag(RegisterTags.PSEUDO).performTextInput(pseudo)
        compose.onNodeWithTag(RegisterTags.PASSWORD).performTextInput("password")
        compose.onNodeWithTag(RegisterTags.SUBMIT).performClick()
    }

    @Test
    fun takenEmailShowsTheMessageUnderTheField() {
        fillAndSubmit("taken@example.com", "someone")
        compose.waitUntil(5000) {
            compose.onAllNodesWithText("This email is already in use").fetchSemanticsNodes().isNotEmpty()
        }
        assertNull(app.tokens.get())
    }

    @Test
    fun takenPseudoShowsTheMessageUnderTheField() {
        fillAndSubmit("fresh@example.com", "taken")
        compose.waitUntil(5000) {
            compose.onAllNodesWithText("This pseudo is already taken").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun validRegistrationStoresTheTokenAndMovesOn() {
        fillAndSubmit("fresh@example.com", "fresh_user")
        compose.waitUntil(5000) {
            compose.onAllNodesWithText("Signed in", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Signed in", substring = true).assertIsDisplayed()
        assertNotNull(app.tokens.get())
        app.tokens.clear()
    }
}
