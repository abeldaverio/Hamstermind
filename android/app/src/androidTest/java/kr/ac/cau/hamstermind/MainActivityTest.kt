package kr.ac.cau.hamstermind

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented test — needs a running emulator or device, and runs with
 * `./gradlew connectedDebugAndroidTest`, not `./gradlew test`.
 *
 * It asserts the activity starts and puts its text on screen, which is the
 * cheapest check that the Compose setup in this module actually works. A
 * project where `assembleDebug` passes but the activity crashes on launch is a
 * real and common state, and a unit test cannot catch it.
 */
@RunWith(AndroidJUnit4::class)
class MainActivityTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun launches_andShowsAppName() {
        // On the Loading screen and on Login alike: the name is never missing.
        composeRule.onNodeWithText("Hamstermind").assertIsDisplayed()
    }
}
