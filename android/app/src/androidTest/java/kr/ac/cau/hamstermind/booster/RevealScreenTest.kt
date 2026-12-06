package kr.ac.cau.hamstermind.booster

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import kr.ac.cau.hamstermind.net.ApiResult
import kr.ac.cau.hamstermind.net.dto.ByRarityDto
import kr.ac.cau.hamstermind.net.dto.CompletionDto
import kr.ac.cau.hamstermind.net.dto.HamsterDto
import kr.ac.cau.hamstermind.net.dto.MeDto
import kr.ac.cau.hamstermind.net.dto.PackCardDto
import kr.ac.cau.hamstermind.net.dto.PackOpeningDto
import kr.ac.cau.hamstermind.net.dto.Rarity
import kr.ac.cau.hamstermind.net.dto.RarityProgressDto
import kr.ac.cau.hamstermind.ui.theme.HamstermindTheme
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import androidx.compose.ui.test.onRoot

/**
 * The reveal with a fake server and a MANUAL Compose clock: the auto-advance
 * delays would otherwise elapse instantly in virtual time.
 *
 * The card is looked up in the UNMERGED tree: the whole screen is one
 * clickable ("tap anywhere"), which merges the card's semantics into it.
 */
@RunWith(AndroidJUnit4::class)
class RevealScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val rarities = listOf(Rarity.COMMON, Rarity.RARE, Rarity.ULTRA_RARE, Rarity.LEGENDARY, Rarity.COMMON)
    private val pack = PackOpeningDto(
        packOpeningId = "p1",
        openedAt = "2026-12-02T00:00:00Z",
        cards = rarities.mapIndexed { i, r ->
            // Unloadable URLs on purpose: the placeholder must hold the frame.
            PackCardDto(HamsterDto("id$i", "Card number $i", "", "@almarts27", "http://invalid.test/$i.jpg", "", r, null, emptyList()), i == 0)
        },
        packCreditLeft = 2,
        nextPackInSeconds = 412,
    )
    private var opens = 0

    private val viewModel by lazy {
        BoosterViewModel(
            loadMe = {
                val p = RarityProgressDto(0, 0)
                ApiResult.Success(MeDto("id", "g", "a@b.com", 3, 412, null, CompletionDto(0, 280, 0.0, ByRarityDto(p, p, p, p))))
            },
            openPackCall = { opens++; ApiResult.Success(pack) },
        )
    }

    @Before
    fun openAPack() {
        compose.mainClock.autoAdvance = false
        compose.setContent { HamstermindTheme { BoosterRoute(onLogout = {}, onOpenSettings = {}, onOpenInventory = {}, onOpenProfile = {}, viewModel = viewModel) } }
        compose.mainClock.advanceTimeBy(100)
        compose.waitForIdle()
        viewModel.openPack()
        compose.mainClock.advanceTimeBy(100)
        // Past the pack-opening intro: these tests are about the cards.
        // RevealIntroTest covers the intro itself.
        compose.mainClock.advanceTimeBy(PACK_INTRO_MILLIS + 100L)
    }

    /**
     * Exactly the build-up and the flip of card [i], plus a frame: past the
     * flip, but before its dwell time ends and the reveal moves on by itself.
     */
    /**
     * The pack's card numbers in the order the reveal shows them: common to
     * legendary, the two commons (cards 0 and 4) in draw order.
     */
    private val revealOrder = listOf(0, 4, 1, 2, 3)

    /** Card [step] of the reveal, as an index into [rarities]. */
    private fun letTheFlipPlay(step: Int) = rarityStyle(rarities[revealOrder[step]]).let {
        compose.mainClock.advanceTimeBy(it.suspenseMillis + it.flipMillis + 100L)
    }

    @Test
    fun cardsAreRevealedOneByOneFromCommonToLegendary() {
        compose.onNodeWithText("Tap to reveal").assertIsDisplayed()
        repeat(5) { i ->
            compose.onNodeWithTag(RevealTags.CARD, useUnmergedTree = true).performClick()
            letTheFlipPlay(i)
            compose.onNodeWithText("Card number ${revealOrder[i]}").assertIsDisplayed()
            assertEquals(i + 1, viewModel.state.value.revealed)
        }
        compose.onNodeWithTag(RevealTags.CARD, useUnmergedTree = true).performClick()
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithText("Your 5 cards").assertIsDisplayed()
        assertEquals(1, opens)
    }

    @Test
    fun skipBeforeTheFirstCardShowsAllFive() {
        compose.onNodeWithTag(RevealTags.SKIP).performClick()
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithText("Your 5 cards").assertIsDisplayed()
        compose.onNodeWithText("2 boosters left").assertExists()
    }

    @Test
    fun theSummaryMarksNewAndDuplicateCardsAndCountsTheNewOnes() {
        compose.onNodeWithTag(RevealTags.SKIP).performClick()
        compose.mainClock.advanceTimeBy(100)
        // The pack has card 0 new and the 4 others already owned.
        compose.onNodeWithTag(ResultTags.NEW_COUNT).assertTextEquals("1 new / 5")
        assertEquals(1, compose.onAllNodesWithTag(CardTags.BADGE_NEW, useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(4, compose.onAllNodesWithTag(CardTags.BADGE_DUPLICATE, useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Test
    fun theRevealShowsTheBadgeOnEachCard() {
        compose.onNodeWithTag(RevealTags.CARD, useUnmergedTree = true).performClick()
        letTheFlipPlay(0)
        compose.onNodeWithTag(CardTags.BADGE_NEW, useUnmergedTree = true).assertExists()
        compose.onNodeWithTag(RevealTags.CARD, useUnmergedTree = true).performClick()
        letTheFlipPlay(1)
        compose.onNodeWithTag(CardTags.BADGE_DUPLICATE, useUnmergedTree = true).assertExists()
    }

    @Test
    fun skipMidwayShowsAllFive() {
        repeat(2) { i -> compose.onNodeWithTag(RevealTags.CARD, useUnmergedTree = true).performClick(); letTheFlipPlay(i) }
        compose.onNodeWithTag(RevealTags.SKIP).performClick()
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithText("Your 5 cards").assertIsDisplayed()
    }

    @Test
    fun backDuringTheRevealGoesToTheSummaryAndNeverReopens() {
        compose.onNodeWithTag(RevealTags.CARD, useUnmergedTree = true).performClick()
        letTheFlipPlay(0)
        Espresso.pressBack()
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithText("Your 5 cards").assertIsDisplayed()
        // Back again closes the summary, without a second opening.
        Espresso.pressBack()
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithText("Open a booster").assertExists()
        assertEquals(1, opens)
    }

    @Test
    fun itAdvancesByItselfWithoutATap() {
        compose.mainClock.advanceTimeBy(800) // the face-down pause
        assertEquals(1, viewModel.state.value.revealed)
        // Card 0 is common: flip 350 ms + dwell 1500 ms, then the next one.
        compose.mainClock.advanceTimeBy(1_900)
        assertEquals(2, viewModel.state.value.revealed)
    }
}

/** A restored screen shows the card already turned over, rather than flipping it again. */
@RunWith(AndroidJUnit4::class)
class RevealRestorationTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun aRestoredScreenDoesNotReplayTheFlip() {
        val card = PackCardDto(HamsterDto("id", "Restored card", "", "@almarts27", "http://invalid.test/x.jpg", "", Rarity.LEGENDARY, null, emptyList()), true)
        val pack = PackOpeningDto("p", "2026-12-02T00:00:00Z", List(5) { card }, 2, 412)
        val restoration = StateRestorationTester(compose)

        compose.mainClock.autoAdvance = false
        restoration.setContent { HamstermindTheme { RevealScreen(pack, revealed = 1, onNext = {}, onSkip = {}) } }
        compose.mainClock.advanceTimeBy(3_000) // the legendary flip has played
        compose.onNodeWithText("Restored card").assertIsDisplayed()

        restoration.emulateSavedInstanceStateRestore()
        // Immediately face up, no build-up or flip from the back.
        compose.mainClock.advanceTimeBy(16)
        compose.onNodeWithText("Restored card").assertIsDisplayed()
    }
}

/** The pack tears open before the first card back (#63). */
@RunWith(AndroidJUnit4::class)
class RevealIntroTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val card = PackCardDto(HamsterDto("id", "Intro card", "", "@almarts27", "http://invalid.test/x.jpg", "", Rarity.COMMON, null, emptyList()), true)
    private val pack = PackOpeningDto("p", "2026-12-02T00:00:00Z", List(5) { card }, 2, 412)
    private var revealed = 0
    private var skipped = false

    private fun show() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            HamstermindTheme {
                RevealScreen(pack, revealed = revealed, onNext = { revealed++ }, onSkip = { skipped = true })
            }
        }
        compose.mainClock.advanceTimeBy(100)
    }

    @Test
    fun theIntroPlaysBeforeTheFirstCardBackAndRevealsNothing() {
        show()
        compose.onNodeWithTag(RevealTags.CARD, useUnmergedTree = true).assertDoesNotExist()
        compose.mainClock.advanceTimeBy(PACK_INTRO_MILLIS - 200L)
        assertEquals(0, revealed)

        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithTag(RevealTags.CARD, useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Tap to reveal").assertIsDisplayed()
        assertEquals(0, revealed)
    }

    @Test
    fun aTapDuringTheIntroOnlyCutsItShort() {
        show()
        compose.onNodeWithTag(RevealTags.SKIP).assertIsDisplayed()
        compose.onRoot().performClick()
        compose.mainClock.advanceTimeBy(100)
        // The face-down card is there, and nothing was turned over.
        compose.onNodeWithTag(RevealTags.CARD, useUnmergedTree = true).assertExists()
        assertEquals(0, revealed)
    }

    @Test
    fun skipWorksDuringTheIntro() {
        show()
        compose.onNodeWithTag(RevealTags.SKIP).performClick()
        assertEquals(true, skipped)
    }
}
