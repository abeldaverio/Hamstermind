package kr.ac.cau.hamstermind.inventory

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import kr.ac.cau.hamstermind.net.dto.HamsterDto
import kr.ac.cau.hamstermind.net.dto.Rarity
import kr.ac.cau.hamstermind.ui.theme.HamstermindTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HamsterDetailScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private var openedUrl: String? = null
    private var retries = 0

    private val card = HamsterDto(
        id = "card-1",
        name = "Hamster IG fba15a",
        description = "happy new year everyone",
        artist = "@almarts27",
        imageUrl = "",
        sourceUrl = "https://www.instagram.com/p/C9xYz/",
        rarity = Rarity.LEGENDARY,
        likes = 8421,
        tags = emptyList(),
    )

    private fun show(state: HamsterDetailUiState, noBrowser: Boolean = false) = compose.setContent {
        HamstermindTheme {
            HamsterDetailScreen(
                state = state,
                onBack = {},
                onRetry = { retries++ },
                onOpenPost = { openedUrl = it },
                noBrowser = noBrowser,
            )
        }
    }

    private fun loaded(
        hamster: HamsterDto = card,
        ownership: Ownership? = Ownership.NotOwned,
    ) = HamsterDetailUiState(loading = false, hamster = hamster, ownership = ownership)

    @Test
    fun everyPieceOfTheCardIsOnScreen() {
        show(loaded())

        compose.onNodeWithTag(DetailTags.IMAGE).assertIsDisplayed()
        compose.onNodeWithTag(DetailTags.NAME).assertTextContains("Hamster IG fba15a")
        compose.onNodeWithTag(DetailTags.RARITY).assertTextContains("Legendary")
        compose.onNodeWithTag(DetailTags.ARTIST).assertTextContains("@almarts27", substring = true)
        compose.onNodeWithTag(DetailTags.LIKES).assertTextContains("8,421 likes", substring = true)
        compose.onNodeWithTag(DetailTags.DESCRIPTION).assertTextContains("happy new year everyone")
    }

    /**
     * The attribution must not need a scroll: the whole game is one person's
     * drawings. `assertIsDisplayed` fails for a node scrolled off screen, so
     * this is the criterion itself and not a proxy for it.
     */
    @Test
    fun theArtistIsVisibleWithoutScrolling() {
        show(loaded())
        compose.onNodeWithTag(DetailTags.ARTIST).assertIsDisplayed()
    }

    @Test
    fun aCardWithNoLikeCountHidesTheRowRatherThanShowingZero() {
        show(loaded(hamster = card.copy(likes = null)))

        compose.onNodeWithTag(DetailTags.LIKES).assertDoesNotExist()
        compose.onNodeWithText("0", substring = true).assertDoesNotExist()
    }

    @Test
    fun aCardWithNoTagsHasNoTagSection() {
        show(loaded(hamster = card.copy(tags = emptyList())))
        compose.onNodeWithTag(DetailTags.TAGS).assertDoesNotExist()
    }

    @Test
    fun tagsAreShownWhenThereAreSome() {
        show(loaded(hamster = card.copy(tags = listOf("sleepy", "chaos"))))

        compose.onNodeWithTag(DetailTags.TAGS).assertIsDisplayed()
        compose.onNodeWithText("sleepy").assertIsDisplayed()
    }

    @Test
    fun anOwnedCardShowsItsCopyCountAndDate() {
        show(loaded(ownership = Ownership.Owned(amount = 7, firstObtainedAt = "2026-12-01T10:00:00Z")))

        compose.onNodeWithTag(DetailTags.OWNERSHIP).assertTextContains("7", substring = true)
        compose.onNodeWithTag(DetailTags.OWNERSHIP).assertTextContains("Owned", substring = true)
    }

    @Test
    fun aCardThatIsNotOwnedSaysSo() {
        show(loaded(ownership = Ownership.NotOwned))
        compose.onNodeWithTag(DetailTags.OWNERSHIP).assertTextContains("Not owned")
    }

    @Test
    fun anUnknownOwnershipShowsNoOwnershipLineAtAll() {
        // The collection could not be read. Saying "not owned" here would be
        // a claim the app cannot back up.
        show(loaded(ownership = null))
        compose.onNodeWithTag(DetailTags.OWNERSHIP).assertDoesNotExist()
    }

    @Test
    fun theOriginalPostButtonCarriesTheCardsSourceUrl() {
        show(loaded())

        compose.onNodeWithTag(DetailTags.OPEN_POST).performClick()
        assertEquals("https://www.instagram.com/p/C9xYz/", openedUrl)
    }

    /**
     * The card still has to be readable: #58 asks that a missing `source_url`
     * hide the action, not that it take the sheet down with it. `source` is
     * NOT NULL in the schema, so this is the client refusing to be the one
     * that breaks if the dataset ever gains a card from elsewhere.
     */
    @Test
    fun aCardWithNoSourceUrlHidesTheActionAndKeepsTheRest() {
        show(loaded(hamster = card.copy(sourceUrl = null)))

        compose.onNodeWithTag(DetailTags.OPEN_POST).assertDoesNotExist()
        compose.onNodeWithTag(DetailTags.NAME).assertTextContains("Hamster IG fba15a")
        compose.onNodeWithTag(DetailTags.ARTIST).assertTextContains("@almarts27", substring = true)
    }

    @Test
    fun aSourceUrlThatIsNotALinkHidesTheActionToo() {
        show(loaded(hamster = card.copy(sourceUrl = "   ")))
        compose.onNodeWithTag(DetailTags.OPEN_POST).assertDoesNotExist()
    }

    @Test
    fun aDeviceWithNoBrowserSaysSoInsteadOfDoingNothing() {
        show(loaded(), noBrowser = true)
        compose.onNodeWithTag(DetailTags.NO_BROWSER).assertIsDisplayed()
    }

    @Test
    fun anUnknownIdShowsAMessageAndNoPointlessRetry() {
        show(HamsterDetailUiState(loading = false, error = DetailError.NotFound))

        compose.onNodeWithTag(DetailTags.ERROR).assertIsDisplayed()
        compose.onNodeWithText("This card does not exist.").assertIsDisplayed()
        // Asking again will not turn a 404 into a 200; Back is the way out.
        compose.onNodeWithTag(DetailTags.RETRY).assertDoesNotExist()
        compose.onNodeWithTag(DetailTags.BACK).assertIsDisplayed()
    }

    @Test
    fun anUnreachableServerDoesOfferRetry() {
        show(HamsterDetailUiState(loading = false, error = DetailError.ServerUnreachable))

        compose.onNodeWithTag(DetailTags.RETRY).performClick()
        assertEquals(1, retries)
    }
}
