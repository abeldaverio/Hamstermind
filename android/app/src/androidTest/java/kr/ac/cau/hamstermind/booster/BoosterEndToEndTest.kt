package kr.ac.cau.hamstermind.booster

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import kr.ac.cau.hamstermind.ClearSessionRule
import kr.ac.cau.hamstermind.MainActivity
import kr.ac.cau.hamstermind.apiIsUp
import kr.ac.cau.hamstermind.testApp
import kr.ac.cau.hamstermind.waitForText
import org.junit.Assert.assertNotEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/**
 * The booster screen against the mock. The mock's pack counter lives in its
 * process memory (4 openings, then 409), so this accepts either outcome of an
 * opening rather than assuming a fresh mock.
 */
@RunWith(AndroidJUnit4::class)
class BoosterEndToEndTest {

    private val compose = createEmptyComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(ClearSessionRule()).around(compose)

    @Before
    fun logIn() {
        assumeTrue("API not running on the host", apiIsUp())
        runBlocking { testApp.authRepository.login("a@b.com", "password") }
    }

    private fun countdownText(): String =
        compose.onNodeWithTag(BoosterTags.COUNTDOWN).fetchSemanticsNode()
            .config[SemanticsProperties.Text].joinToString { it.text }

    @Test
    fun theCountdownRunsAndAPackOpens() {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitForText("Open a booster")
            compose.waitUntil(10_000) {
                compose.onAllNodes(androidx.compose.ui.test.hasTestTag(BoosterTags.STOCK))
                    .fetchSemanticsNodes().isNotEmpty()
            }

            val hasCredit = runCatching { countdownText() }.isSuccess
            if (hasCredit) {
                val before = countdownText()
                Thread.sleep(2_500)
                compose.waitForIdle()
                assertNotEquals("the countdown must move", before, countdownText())
            }

            compose.onNodeWithTag(BoosterTags.OPEN).performClick()
            compose.waitUntil(10_000) {
                listOf("Skip", "No booster available yet").any { text ->
                    compose.onAllNodes(androidx.compose.ui.test.hasText(text)).fetchSemanticsNodes().isNotEmpty()
                }
            }
            // Opened: skip the reveal to the summary, then back to the stock.
            if (compose.onAllNodes(androidx.compose.ui.test.hasText("Skip")).fetchSemanticsNodes().isNotEmpty()) {
                compose.onNodeWithTag(RevealTags.SKIP).performClick()
                compose.waitForText("Your 5 cards")
                compose.onNodeWithTag(ResultTags.DONE).performScrollTo().performClick()
                compose.waitForText("Open a booster")
            }
        }
    }
}
