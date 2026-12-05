package kr.ac.cau.hamstermind.profile

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import kr.ac.cau.hamstermind.net.dto.HamsterDto
import kr.ac.cau.hamstermind.net.dto.Rarity
import kr.ac.cau.hamstermind.ui.theme.HamstermindTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PublicProfileScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private var back = 0
    private var searches = 0
    private var retries = 0
    private var openedCard: String? = null
    private var typed = ""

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
        title: String? = "The best nine",
        percent: Double = 41.7,
    ) = PublicProfileUiState.Content(
        pseudo = "demo",
        createdAt = "2026-11-18T09:12:00.000Z",
        completionPercent = percent,
        showcaseTitle = title,
        slots = slots,
        score = score,
    )

    /** [query] starts empty unless a test needs the field already filled. */
    private fun show(state: PublicProfileUiState, query: String = "") {
        compose.setContent {
            HamstermindTheme {
                // The screen is stateless; the field is driven here the way the
                // ViewModel drives it in the app.
                var value by remember { mutableStateOf(query) }
                PublicProfileScreen(
                    state = state,
                    query = value,
                    onQueryChange = { value = it; typed = it },
                    onSearch = { searches++ },
                    onRetry = { retries++ },
                    onBack = { back++ },
                    onOpenCard = { openedCard = it },
                )
            }
        }
    }

    @Test
    fun theScreenOpensOnAnEmptyFieldAndAnExplanation() {
        show(PublicProfileUiState.Idle)

        compose.onNodeWithTag(PublicProfileTags.FIELD).assertIsDisplayed()
        compose.onNodeWithTag(PublicProfileTags.HINT).assertIsDisplayed()
        compose.onNodeWithTag(PublicProfileTags.PSEUDO).assertDoesNotExist()
        compose.onNodeWithTag(ShowcaseGridTags.slot(1)).assertDoesNotExist()
    }

    @Test
    fun aBlankFieldCannotBeSubmitted() {
        show(PublicProfileUiState.Idle)

        compose.onNodeWithTag(PublicProfileTags.SEARCH).assertIsNotEnabled()

        compose.onNodeWithTag(PublicProfileTags.FIELD).performTextInput("demo")
        compose.onNodeWithTag(PublicProfileTags.SEARCH).assertIsEnabled()
        compose.onNodeWithTag(PublicProfileTags.SEARCH).performClick()

        assertEquals("demo", typed)
        assertEquals(1, searches)
    }

    @Test
    fun loadingShowsASpinnerAndNoProfile() {
        show(PublicProfileUiState.Loading, query = "demo")

        compose.onNodeWithTag(PublicProfileTags.LOADING).assertIsDisplayed()
        compose.onNodeWithTag(PublicProfileTags.PSEUDO).assertDoesNotExist()
        // The field is not resubmittable while the answer is on its way.
        compose.onNodeWithTag(PublicProfileTags.SEARCH).assertIsNotEnabled()
    }

    @Test
    fun aFoundPlayerShowsPseudoDateCompletionTitleAndScore() {
        show(content(slots = mapOf(1 to card(1)), score = 1), query = "demo")

        compose.onNodeWithTag(PublicProfileTags.PSEUDO).assertTextEquals("demo")
        compose.onNodeWithTag(PublicProfileTags.MEMBER_SINCE).assertTextContains("2026", substring = true)
        compose.onNodeWithTag(PublicProfileTags.COMPLETION).assertTextContains("41.7", substring = true)
        compose.onNodeWithTag(PublicProfileTags.SHOWCASE_TITLE).assertTextEquals("The best nine")
        compose.onNodeWithTag(PublicProfileTags.SHOWCASE_SCORE).assertTextEquals("1 / 270")
    }

    /** No `owned / total` here: the public profile carries only the percentage. */
    @Test
    fun theCompletionIsAPercentageAndNotAnInventedPair() {
        show(content(percent = 41.7), query = "demo")

        compose.onNodeWithTag(PublicProfileTags.COMPLETION).assertTextEquals("Collection 41.7%")
    }

    @Test
    fun anUntitledShowcaseFallsBackToALabelAndNotToAnEmptyLine() {
        show(content(title = null), query = "demo")

        compose.onNodeWithTag(PublicProfileTags.SHOWCASE_TITLE).assertTextEquals("Showcase")
    }

    /**
     * The criterion of the ticket: the same positional grid as the owner's
     * profile. The guarantee is structural — both screens call the one
     * [ShowcaseGrid] — and this checks the result geometrically, exactly as
     * `ProfileScreenTest` does for the owner's own view.
     */
    @Test
    fun aCardAtPositionFiveIsInTheCentreCell() {
        show(content(slots = mapOf(5 to card(42)), score = 1), query = "demo")

        compose.onNodeWithTag(PublicProfileTags.CONTENT)
            .performScrollToNode(hasTestTag(ShowcaseGridTags.slot(5)))

        compose.onNodeWithTag(ShowcaseGridTags.slot(5)).assertContentDescriptionEquals("Hamster 42")
        compose.onNodeWithTag(ShowcaseGridTags.slot(1)).assertTextEquals("+")

        val five = compose.onNodeWithTag(ShowcaseGridTags.slot(5)).fetchSemanticsNode().boundsInRoot
        val one = compose.onNodeWithTag(ShowcaseGridTags.slot(1)).fetchSemanticsNode().boundsInRoot
        val nine = compose.onNodeWithTag(ShowcaseGridTags.slot(9)).fetchSemanticsNode().boundsInRoot
        assertTrue("to the right of the first column", five.left > one.left)
        assertTrue("below the first row", five.top > one.top)
        assertTrue("left of the last column", five.left < nine.left)
        assertTrue("above the last row", five.top < nine.top)
    }

    @Test
    fun tappingACardOpensItAndTappingAnEmptyCellDoesNothing() {
        show(content(slots = mapOf(3 to card(7)), score = 1), query = "demo")

        compose.onNodeWithTag(PublicProfileTags.CONTENT)
            .performScrollToNode(hasTestTag(ShowcaseGridTags.slot(3)))
        compose.onNodeWithTag(ShowcaseGridTags.slot(3)).performClick()
        assertEquals("card-7", openedCard)

        openedCard = null
        compose.onNodeWithTag(ShowcaseGridTags.slot(4)).performClick()
        assertEquals(null, openedCard)
    }

    /**
     * The ticket's own criterion, and the one worth a test: nobody edits
     * another player's showcase. No remove button on any of the nine cells,
     * and none of the owner's controls anywhere on the screen.
     */
    @Test
    fun noEditingControlIsReachable() {
        show(content(slots = (1..9).associateWith { card(it) }, score = 9), query = "demo")

        compose.onNodeWithTag(PublicProfileTags.CONTENT)
            .performScrollToNode(hasTestTag(ShowcaseGridTags.slot(9)))

        for (position in 1..9) {
            compose.onNodeWithTag(ShowcaseGridTags.clear(position)).assertDoesNotExist()
        }
        compose.onNodeWithTag(ProfileTags.EDIT_SHOWCASE).assertDoesNotExist()
        compose.onNodeWithTag(ShowcaseTags.TITLE_FIELD).assertDoesNotExist()
        compose.onNodeWithTag(ShowcaseTags.SAVE).assertDoesNotExist()
    }

    @Test
    fun aPlayerWithoutAShowcaseShowsNineEmptyCellsAMessageAndAZeroScore() {
        show(content(slots = emptyMap(), score = 0), query = "demo")

        compose.onNodeWithTag(PublicProfileTags.SHOWCASE_SCORE).assertTextEquals("0 / 270")
        compose.onNodeWithTag(PublicProfileTags.SHOWCASE_EMPTY).assertIsDisplayed()

        compose.onNodeWithTag(PublicProfileTags.CONTENT)
            .performScrollToNode(hasTestTag(ShowcaseGridTags.slot(9)))
        for (position in 1..9) {
            compose.onNodeWithTag(ShowcaseGridTags.slot(position)).assertTextEquals("+")
        }
    }

    @Test
    fun anUnknownPseudoSaysSoAndOffersNoRetry() {
        show(PublicProfileUiState.NotFound, query = "nobody")

        compose.onNodeWithTag(PublicProfileTags.MESSAGE)
            .assertTextEquals("No player has this pseudo.")
        // Retrying the same question would get the same answer; the field is
        // the control that can change it, and it is still there.
        compose.onNodeWithTag(PublicProfileTags.RETRY).assertDoesNotExist()
        compose.onNodeWithTag(PublicProfileTags.FIELD).assertIsDisplayed()
        compose.onNodeWithTag(ShowcaseGridTags.slot(1)).assertDoesNotExist()
    }

    @Test
    fun anUnregistrablePseudoGetsItsOwnMessage() {
        show(PublicProfileUiState.InvalidPseudo, query = "ab")

        compose.onNodeWithTag(PublicProfileTags.MESSAGE)
            .assertTextContains("3 to 24", substring = true)
        compose.onNodeWithTag(PublicProfileTags.RETRY).assertDoesNotExist()
    }

    @Test
    fun anUnreachableServerOffersARetry() {
        show(PublicProfileUiState.Unreachable, query = "demo")

        compose.onNodeWithTag(PublicProfileTags.MESSAGE).assertIsDisplayed()
        compose.onNodeWithTag(PublicProfileTags.RETRY).performClick()

        assertEquals(1, retries)
    }

    @Test
    fun anUnexpectedStatusIsShownWithItsNumber() {
        show(PublicProfileUiState.Failed(500), query = "demo")

        compose.onNodeWithTag(PublicProfileTags.MESSAGE).assertTextContains("500", substring = true)
        compose.onNodeWithTag(PublicProfileTags.RETRY).performClick()

        assertEquals(1, retries)
    }

    @Test
    fun backLeavesTheScreen() {
        show(PublicProfileUiState.Idle)

        compose.onNodeWithTag(PublicProfileTags.BACK).performClick()

        assertEquals(1, back)
    }
}
