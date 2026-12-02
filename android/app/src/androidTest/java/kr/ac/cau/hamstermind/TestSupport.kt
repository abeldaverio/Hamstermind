package kr.ac.cau.hamstermind

import androidx.test.core.app.ApplicationProvider
import java.net.HttpURLConnection
import java.net.URL
import org.junit.rules.ExternalResource

/** The app under test, for its token store and API. */
val testApp: HamstermindApp get() = ApplicationProvider.getApplicationContext()

/**
 * Wipes the stored token BEFORE the activity starts. The session decides the
 * landing screen at launch, so a token left by a previous test would open the
 * app on the logged-in screen. Put it outside the compose rule in a RuleChain.
 */
class ClearSessionRule : ExternalResource() {
    override fun before() = testApp.tokens.clear()
    override fun after() = testApp.tokens.clear()
}

/** Whether the API answers on the host (`cd api && MOCK=1 npm run dev`). */
fun apiIsUp(): Boolean = try {
    (URL(BuildConfig.API_BASE_URL + "health").openConnection() as HttpURLConnection).run {
        connectTimeout = 2000
        readTimeout = 2000
        responseCode == 200
    }
} catch (_: Exception) {
    false
}

/**
 * Waits until [text] is on screen. Needed after launch: the startup token
 * check runs on Dispatchers.IO, which Compose's idling does not track, so the
 * Loading screen can still be up when a plain onNodeWithText looks.
 */
fun androidx.compose.ui.test.junit4.ComposeTestRule.waitForText(text: String, timeoutMs: Long = 10_000) =
    waitUntil(timeoutMs) {
        onAllNodes(androidx.compose.ui.test.hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
    }
