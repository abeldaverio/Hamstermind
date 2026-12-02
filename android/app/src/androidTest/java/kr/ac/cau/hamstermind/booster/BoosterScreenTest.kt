package kr.ac.cau.hamstermind.booster

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import kr.ac.cau.hamstermind.ui.theme.HamstermindTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The three stock states, rendered from a given state. */
@RunWith(AndroidJUnit4::class)
class BoosterScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private fun show(state: BoosterUiState) = compose.setContent {
        HamstermindTheme {
            BoosterScreen(
                state, onOpen = {}, onRevealNext = {}, onSkip = {}, onDismissOpened = {}, onRetry = {}, onLogout = {},
            )
        }
    }

    @Test
    fun threeCreditsShowTheCountAndTheCountdown() {
        show(BoosterUiState(loading = false, credit = 3, secondsLeft = 412))
        compose.onNodeWithTag(BoosterTags.STOCK).assertTextEquals("3 boosters")
        compose.onNodeWithTag(BoosterTags.COUNTDOWN).assertTextEquals("Next booster in 6:52")
        compose.onNodeWithTag(BoosterTags.OPEN).assertIsEnabled()
    }

    @Test
    fun oneCreditIsSingular() {
        show(BoosterUiState(loading = false, credit = 1, secondsLeft = 60))
        compose.onNodeWithTag(BoosterTags.STOCK).assertTextEquals("1 booster")
    }

    @Test
    fun fullStockHidesTheCountdown() {
        show(BoosterUiState(loading = false, credit = 10, secondsLeft = null))
        compose.onNodeWithTag(BoosterTags.STOCK).assertTextEquals("Stock full (10)")
        compose.onNodeWithTag(BoosterTags.COUNTDOWN).assertDoesNotExist()
    }

    @Test
    fun emptyStockDisablesOpening() {
        show(BoosterUiState(loading = false, credit = 0, secondsLeft = 95))
        compose.onNodeWithTag(BoosterTags.STOCK).assertTextEquals("No booster available")
        compose.onNodeWithTag(BoosterTags.COUNTDOWN).assertTextEquals("Next booster in 1:35")
        compose.onNodeWithTag(BoosterTags.OPEN).assertIsNotEnabled()
    }

    @Test
    fun atZeroItSaysArrivingRatherThanCountingAnotherCredit() {
        show(BoosterUiState(loading = false, credit = 3, secondsLeft = 0, awaitingServer = true))
        compose.onNodeWithTag(BoosterTags.STOCK).assertTextEquals("3 boosters")
        compose.onNodeWithTag(BoosterTags.COUNTDOWN).assertTextEquals("A booster is arriving…")
    }
}
