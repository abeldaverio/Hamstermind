package kr.ac.cau.hamstermind.profile

import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import kr.ac.cau.hamstermind.net.dto.ByRarityDto
import kr.ac.cau.hamstermind.net.dto.CompletionDto
import kr.ac.cau.hamstermind.net.dto.HamsterDto
import kr.ac.cau.hamstermind.net.dto.Rarity
import kr.ac.cau.hamstermind.net.dto.RarityProgressDto
import kr.ac.cau.hamstermind.ui.theme.HamstermindTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProfileScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private var back = 0
    private var edits = 0
    private var settings = 0
    private var retries = 0
    private var viewPlayer = 0
    private var about = 0
    private var openedCard: String? = null

    private fun card(i: Int, rarity: Rarity = Rarity.COMMON) = HamsterDto(
        id = "card-$i",
        name = "Hamster $i",
        description = "d",
        artist = "@almarts27",
        imageUrl = "",
        sourceUrl = "https://www.instagram.com/p/$i/",
        rarity = rarity,
        likes = null,
        tags = emptyList(),
    )

    private fun content(
        slots: Map<Int, HamsterDto> = emptyMap(),
        score: Int = 0,
        title: String? = "My nine best",
        owned: Int = 47,
        percent: Double = 16.8,
    ) = ProfileUiState.Content(
        pseudo = "leo-dev",
        createdAt = "2026-11-18T09:12:00.000Z",
        completion = CompletionDto(
            owned = owned, total = 280, percent = percent,
            byRarity = ByRarityDto(
                common = RarityProgressDto(30, 145),
                rare = RarityProgressDto(13, 86),
                ultraRare = RarityProgressDto(3, 39),
                legendary = RarityProgressDto(1, 10),
            ),
        ),
        showcaseTitle = title,
        slots = slots,
        score = score,
    )

    private fun show(state: ProfileUiState) {
        compose.setContent {
            HamstermindTheme {
                ProfileScreen(
                    state = state,
                    onBack = { back++ },
                    onEditShowcase = { edits++ },
                    onOpenSettings = { settings++ },
                    onOpenCard = { openedCard = it },
                    onViewPlayer = { viewPlayer++ },
                    onOpenAbout = { about++ },
                    onRetry = { retries++ },
                )
            }
        }
    }

    @Test
    fun loadingShowsASpinnerAndNoProfile() {
        show(ProfileUiState.Loading)

        compose.onNodeWithTag(ProfileTags.LOADING).assertIsDisplayed()
        compose.onNodeWithTag(ProfileTags.PSEUDO).assertDoesNotExist()
    }

    @Test
    fun errorOffersARetry() {
        show(ProfileUiState.Error)

        compose.onNodeWithTag(ProfileTags.ERROR).assertIsDisplayed()
        compose.onNodeWithTag(ProfileTags.RETRY).performClick()
        assertEquals(1, retries)
    }

    @Test
    fun thePseudoAndTheSignupDateAreDisplayed() {
        show(content())

        compose.onNodeWithTag(ProfileTags.PSEUDO).assertTextEquals("leo-dev")
        // The wording is the locale's; the year is the part that must be there.
        compose.onNodeWithTag(ProfileTags.MEMBER_SINCE).assertTextContains("2026", substring = true)
    }

    @Test
    fun theOverallCompletionCarriesBothFiguresAndOneDecimal() {
        show(content())

        compose.onNodeWithTag(ProfileTags.COMPLETION).assertTextEquals("47 / 280 — 16.8%")
    }

    /** A whole percentage must still print its decimal, not "40%". */
    @Test
    fun aWholePercentageKeepsItsDecimal() {
        show(content(owned = 112, percent = 40.0))

        compose.onNodeWithTag(ProfileTags.COMPLETION).assertTextEquals("112 / 280 — 40.0%")
    }

    @Test
    fun theFourRaritiesAreListedWithTheirCounters() {
        show(content())

        compose.onNodeWithTag(CompletionByRarityTags.row(Rarity.COMMON)).assertTextContains("30 / 145")
        compose.onNodeWithTag(CompletionByRarityTags.row(Rarity.RARE)).assertTextContains("13 / 86")
        compose.onNodeWithTag(CompletionByRarityTags.row(Rarity.ULTRA_RARE)).assertTextContains("3 / 39")
        compose.onNodeWithTag(CompletionByRarityTags.row(Rarity.LEGENDARY)).assertTextContains("1 / 10")
    }

    /** Including the rarity nobody has: "0 / 10" is the point of a breakdown. */
    @Test
    fun aRarityAtZeroIsStillDrawn() {
        compose.setContent {
            HamstermindTheme {
                CompletionByRarity(
                    ByRarityDto(
                        common = RarityProgressDto(0, 145),
                        rare = RarityProgressDto(0, 86),
                        ultraRare = RarityProgressDto(0, 39),
                        legendary = RarityProgressDto(0, 10),
                    ),
                )
            }
        }

        compose.onNodeWithTag(CompletionByRarityTags.row(Rarity.LEGENDARY)).assertTextContains("0 / 10")
    }

    @Test
    fun theScoreIsShownOverTwoHundredAndSeventy() {
        show(content(slots = mapOf(1 to card(1, Rarity.LEGENDARY)), score = 30))

        compose.onNodeWithTag(ProfileTags.SHOWCASE_SCORE).assertTextEquals("30 / 270")
    }

    @Test
    fun theShowcaseTitleFallsBackWhenUnset() {
        show(content(title = null))

        compose.onNodeWithTag(ProfileTags.SHOWCASE_TITLE).assertTextEquals("My showcase")
    }

    @Test
    fun anEmptyShowcaseSaysSoAndStillDrawsNineCells() {
        show(content(slots = emptyMap(), score = 0))

        compose.onNodeWithTag(ProfileTags.SHOWCASE_EMPTY).assertIsDisplayed()
        for (position in 1..9) {
            compose.onNodeWithTag(ShowcaseGridTags.slot(position)).assertExists()
        }
    }

    /**
     * The ticket's pitfall, as a test: one card at position 5 belongs in the
     * middle cell. Walking the API's sparse list in order would put it first.
     */
    @Test
    fun aCardAtPositionFiveIsInTheCentreCell() {
        show(content(slots = mapOf(5 to card(42)), score = 1))

        // The card is an image, so its name is its content description.
        compose.onNodeWithTag(ShowcaseGridTags.slot(5))
            .assertContentDescriptionEquals("Hamster 42")
        // and the top-left cell is still the empty placeholder
        compose.onNodeWithTag(ShowcaseGridTags.slot(1)).assertTextEquals("+")

        // The criterion is geometric, not just "the right tag holds it": the
        // filled cell must sit in the middle column of the middle row.
        val five = compose.onNodeWithTag(ShowcaseGridTags.slot(5)).fetchSemanticsNode().boundsInRoot
        val one = compose.onNodeWithTag(ShowcaseGridTags.slot(1)).fetchSemanticsNode().boundsInRoot
        val nine = compose.onNodeWithTag(ShowcaseGridTags.slot(9)).fetchSemanticsNode().boundsInRoot
        assertTrue("to the right of the first column", five.left > one.left)
        assertTrue("below the first row", five.top > one.top)
        assertTrue("left of the last column", five.left < nine.left)
        assertTrue("above the last row", five.top < nine.top)
    }

    /**
     * 3 columns and 3 rows, all on screen with no horizontal scrolling: cells
     * 1-2-3 share a top edge, 1-4-7 share a left edge, and the third column
     * ends inside the display.
     */
    @Test
    fun theGridIsThreeByThreeAndFitsTheWidth() {
        show(content(slots = (1..9).associateWith { card(it) }, score = 9))

        val bounds = (1..9).map { compose.onNodeWithTag(ShowcaseGridTags.slot(it)).fetchSemanticsNode().boundsInRoot }
        val rootWidth = compose.onNodeWithTag(ProfileTags.SCREEN).fetchSemanticsNode().size.width

        assertEquals(bounds[0].top, bounds[1].top)
        assertEquals(bounds[1].top, bounds[2].top)
        assertEquals(bounds[0].left, bounds[3].left)
        assertEquals(bounds[3].left, bounds[6].left)
        assertTrue("row 2 below row 1", bounds[3].top > bounds[0].top)
        assertTrue("row 3 below row 2", bounds[6].top > bounds[3].top)
        assertTrue("third column ends inside the screen", bounds[2].right <= rootWidth + 1f)
    }

    /** Read-only: a tap opens the card, and no cell offers a remove button. */
    @Test
    fun tappingAShowcaseCardOpensThatCard() {
        show(content(slots = mapOf(3 to card(7)), score = 1))

        compose.onNodeWithTag(ShowcaseGridTags.slot(3)).performClick()
        assertEquals("card-7", openedCard)
        compose.onNodeWithTag(ShowcaseGridTags.clear(3)).assertDoesNotExist()
    }

    @Test
    fun tappingAnEmptyCellDoesNothing() {
        show(content(slots = mapOf(3 to card(7)), score = 1))

        compose.onNodeWithTag(ShowcaseGridTags.slot(4)).performClick()
        assertEquals(null, openedCard)
    }

    @Test
    fun theEditButtonAndTheHeaderActionsReportBack() {
        show(content())

        compose.onNodeWithTag(ProfileTags.CONTENT).performScrollToNode(hasTestTag(ProfileTags.EDIT_SHOWCASE))
        compose.onNodeWithTag(ProfileTags.EDIT_SHOWCASE).performClick()
        compose.onNodeWithTag(ProfileTags.SETTINGS).performClick()
        compose.onNodeWithTag(ProfileTags.BACK).performClick()

        assertEquals(1, edits)
        assertEquals(1, settings)
        assertEquals(1, back)
    }

    /**
     * #57's entry point. On the profile and not on the booster screen: the
     * question "whose showcase can I look at" comes after composing one's own.
     */
    @Test
    fun theProfileOffersTheLookupOfAnotherPlayer() {
        show(content())

        compose.onNodeWithTag(ProfileTags.CONTENT)
            .performScrollToNode(hasTestTag(ProfileTags.VIEW_PLAYER))
        compose.onNodeWithTag(ProfileTags.VIEW_PLAYER).performClick()

        assertEquals(1, viewPlayer)
    }

    /**
     * #58 wants the credits within two taps of the profile. This is the first
     * of them, and the assertion is the whole criterion: the entry exists, it
     * is reachable from this screen, and nothing else had to be opened first.
     */
    @Test
    fun theCreditsAreOneTapFromTheProfile() {
        show(content())

        compose.onNodeWithTag(ProfileTags.CONTENT)
            .performScrollToNode(hasTestTag(ProfileTags.ABOUT))
        compose.onNodeWithTag(ProfileTags.ABOUT).performClick()

        assertEquals(1, about)
    }
}
