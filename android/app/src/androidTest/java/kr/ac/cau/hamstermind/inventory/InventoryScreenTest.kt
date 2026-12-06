package kr.ac.cau.hamstermind.inventory

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import kr.ac.cau.hamstermind.net.dto.CollectionItemDto
import kr.ac.cau.hamstermind.net.dto.HamsterDto
import kr.ac.cau.hamstermind.net.dto.Rarity
import kr.ac.cau.hamstermind.ui.theme.HamstermindTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The four states of each pane, rendered from a given state. No network. */
@RunWith(AndroidJUnit4::class)
class InventoryScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private var selectedTab: InventoryTab? = null
    private var retries = 0
    private var boosterTaps = 0
    private var openedCardId: String? = null

    private fun card(id: Int, url: String = "") = HamsterDto(
        id = "card-$id",
        name = "Hamster $id",
        description = "d",
        artist = "@almarts27",
        imageUrl = url,
        sourceUrl = "https://www.instagram.com/p/$id/",
        rarity = Rarity.entries[id % Rarity.entries.size],
        likes = null,
        tags = emptyList(),
    )

    private fun show(state: InventoryUiState) = compose.setContent {
        HamstermindTheme {
            InventoryScreen(
                state = state,
                onSelectTab = { selectedTab = it },
                onSelectRarity = {},
                onSelectSort = {},
                onResetFilters = {},
                onLoadMore = {},
                onRetry = { retries++ },
                onBack = {},
                onGoToBooster = { boosterTaps++ },
                onOpenCard = { openedCardId = it },
            )
        }
    }

    @Test
    fun anEmptyCollectionOffersABooster() {
        show(InventoryUiState(collection = CollectionPane(loaded = true)))

        compose.onNodeWithTag(InventoryTags.EMPTY).assertIsDisplayed()
        compose.onNodeWithText("No cards yet").assertIsDisplayed()
        compose.onNodeWithTag(InventoryTags.GO_TO_BOOSTER).performClick()
        assertEquals(1, boosterTaps)
    }

    @Test
    fun aCollectionThatHasNotAnsweredYetShowsASpinnerNotAnEmptyState() {
        show(InventoryUiState(collection = CollectionPane(loading = true)))

        compose.onNodeWithTag(InventoryTags.LOADING).assertIsDisplayed()
    }

    @Test
    fun theCollectionShowsItsCards() {
        val items = (1..4).map { CollectionItemDto(card(it), amount = 1, firstObtainedAt = "2026-12-01T10:00:00Z") }
        show(InventoryUiState(collection = CollectionPane(items = items, loaded = true, totalOwned = 4, totalCards = 280)))

        compose.onNodeWithTag(InventoryTags.GRID).assertIsDisplayed()
        compose.onNodeWithText("Hamster 1").assertIsDisplayed()
    }

    /** The grid cell is the way into the card page (#49). */
    @Test
    fun tappingACellOpensThatCard() {
        show(
            InventoryUiState(
                tab = InventoryTab.CATALOGUE,
                catalogue = CataloguePane(items = listOf(card(1), card(2)), pagesLoaded = 1, total = 2, exhausted = true),
            ),
        )

        compose.onNodeWithText("Hamster 2").performClick()
        assertEquals("card-2", openedCardId)
    }

    @Test
    fun aFailureWithNothingLoadedOffersRetry() {
        show(InventoryUiState(collection = CollectionPane(loaded = true, error = InventoryError.ServerUnreachable)))

        compose.onNodeWithTag(InventoryTags.ERROR).assertIsDisplayed()
        // The emulator is online, so this is the server-side message, naming
        // the address it tried — not "check your connection" (#64).
        compose.onNodeWithText("Server unreachable at 10.0.2.2:3000", substring = true).assertIsDisplayed()
        compose.onNodeWithTag(InventoryTags.RETRY).performClick()
        assertEquals(1, retries)
    }

    @Test
    fun theTabsAreBothReachable() {
        show(InventoryUiState(catalogue = CataloguePane(items = listOf(card(1)), pagesLoaded = 1, total = 280)))

        compose.onNodeWithTag(InventoryTags.TAB_CATALOGUE).performClick()
        assertEquals(InventoryTab.CATALOGUE, selectedTab)
        compose.onNodeWithTag(InventoryTags.TAB_COLLECTION).performClick()
        assertEquals(InventoryTab.COLLECTION, selectedTab)
    }

    @Test
    fun aPageThatFailedKeepsTheCardsAndRetriesInTheFooter() {
        show(
            InventoryUiState(
                tab = InventoryTab.CATALOGUE,
                catalogue = CataloguePane(
                    items = (1..6).map { card(it) },
                    pagesLoaded = 1,
                    total = 280,
                    error = InventoryError.ServerUnreachable,
                ),
            ),
        )

        // The criterion: "a Retry button that does not lose the pages already
        // loaded". The cards are still there...
        compose.onNodeWithText("Hamster 1").assertIsDisplayed()
        // ...and the retry is at the end of them. Since #48 put a filter bar
        // above the grid, six cards no longer leave the footer on screen at
        // once — which is exactly how a player meets it: at the bottom of
        // what loaded.
        compose.onNodeWithTag(InventoryTags.GRID)
            .performScrollToNode(hasTestTag(InventoryTags.RETRY))
        compose.onNodeWithTag(InventoryTags.RETRY).assertIsDisplayed()
    }

    /**
     * A URL that cannot resolve. Coil falls back to the `error` painter, which
     * is the same size as the placeholder, and the image sits in an
     * `aspectRatio(1f)` box — so the cell cannot change height and the cards
     * after it cannot jump.
     */
    @Test
    fun aBrokenImageKeepsTheCellItsSize() {
        val good = card(1)
        val broken = card(2, url = "https://this-host-does-not-resolve.invalid/x.jpg")
        show(
            InventoryUiState(
                tab = InventoryTab.CATALOGUE,
                catalogue = CataloguePane(items = listOf(good, broken), pagesLoaded = 1, total = 2, exhausted = true),
            ),
        )

        compose.waitForIdle()
        compose.onNodeWithText("Hamster 1").assertHeightIsAtLeast(1.dp)
        compose.onNodeWithText("Hamster 2").assertIsDisplayed()

        val heights = listOf("Hamster 1", "Hamster 2").map {
            compose.onNodeWithText(it).fetchSemanticsNode().size.height
        }
        assertEquals(heights[0], heights[1])
    }
}
