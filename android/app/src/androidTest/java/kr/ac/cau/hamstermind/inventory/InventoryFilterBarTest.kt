package kr.ac.cau.hamstermind.inventory

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import kr.ac.cau.hamstermind.net.dto.CollectionDto
import kr.ac.cau.hamstermind.net.dto.CollectionItemDto
import kr.ac.cau.hamstermind.net.dto.CollectionSort
import kr.ac.cau.hamstermind.net.dto.HamsterDto
import kr.ac.cau.hamstermind.net.dto.Rarity
import kr.ac.cau.hamstermind.ui.theme.HamstermindTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InventoryFilterBarTest {

    @get:Rule
    val compose = createComposeRule()

    private var pickedRarity: Rarity? = null
    private var pickedSort: CollectionSort? = null
    private var resets = 0

    private fun card(i: Int) = HamsterDto(
        id = "card-$i",
        name = "Hamster $i",
        description = "d",
        artist = "@almarts27",
        imageUrl = "",
        sourceUrl = "https://www.instagram.com/p/$i/",
        rarity = Rarity.COMMON,
        likes = null,
        tags = emptyList(),
    )

    private fun show(state: InventoryUiState) = compose.setContent {
        HamstermindTheme {
            InventoryScreen(
                state = state,
                onSelectTab = {},
                onSelectRarity = { pickedRarity = it },
                onSelectSort = { pickedSort = it },
                onResetFilters = { resets++ },
                onLoadMore = {},
                onRetry = {},
                onBack = {},
                onGoToBooster = {},
                onOpenCard = {},
            )
        }
    }

    private fun catalogue(items: Int, total: Int, rarity: Rarity? = null) = InventoryUiState(
        tab = InventoryTab.CATALOGUE,
        filters = InventoryFilters(rarity = rarity),
        catalogue = CataloguePane(
            items = (1..items).map { card(it) },
            pagesLoaded = 1,
            total = total,
            exhausted = true,
        ),
    )

    private fun collection(owned: Int, rarity: Rarity? = null, sort: CollectionSort = CollectionSort.NAME) =
        InventoryUiState(
            filters = InventoryFilters(rarity = rarity, sort = sort),
            collection = CollectionPane(
                items = (1..owned).map { CollectionItemDto(card(it), 1, "2026-12-01T10:00:00Z") },
                totalOwned = owned,
                totalCards = 280,
                loaded = true,
            ),
        )

    // ── the chips ───────────────────────────────────────────────────────────

    @Test
    fun allFourRaritiesAreOfferedAndTheActiveOneLooksActive() {
        show(catalogue(items = 10, total = 10, rarity = Rarity.LEGENDARY))

        Rarity.entries.forEach { compose.onNodeWithTag(FilterTags.rarityChip(it)).assertExists() }
        compose.onNodeWithTag(FilterTags.rarityChip(Rarity.LEGENDARY)).assertIsSelected()
    }

    @Test
    fun tappingAChipReportsThatRarity() {
        show(catalogue(items = 50, total = 280))

        compose.onNodeWithTag(FilterTags.rarityChip(Rarity.ULTRA_RARE)).performClick()
        assertEquals(Rarity.ULTRA_RARE, pickedRarity)
    }

    /**
     * Deselection is the ViewModel's job, so the chip reports the same rarity
     * either way. This pins the contract between the two.
     */
    @Test
    fun tappingTheActiveChipReportsItAgainRatherThanNull() {
        show(catalogue(items = 10, total = 10, rarity = Rarity.LEGENDARY))

        compose.onNodeWithTag(FilterTags.rarityChip(Rarity.LEGENDARY)).performClick()
        assertEquals(Rarity.LEGENDARY, pickedRarity)
    }

    // ── the count ───────────────────────────────────────────────────────────

    @Test
    fun theCountIsTheServersTotalNotTheNumberOfCardsLoaded() {
        // One page of 50 loaded out of 280: the bar must say 280.
        show(catalogue(items = 50, total = 280))
        compose.onNodeWithTag(FilterTags.COUNT).assertTextEquals("280 cards")
    }

    @Test
    fun aFilteredCatalogueCountsWhatTheFilterMatched() {
        show(catalogue(items = 10, total = 10, rarity = Rarity.LEGENDARY))
        compose.onNodeWithTag(FilterTags.COUNT).assertTextEquals("10 cards")
    }

    /**
     * `total_owned` is unfiltered by design server-side, so the collection's
     * count has to come from the items themselves.
     */
    @Test
    fun theCollectionCountsItsOwnItems() {
        show(collection(owned = 5))
        compose.onNodeWithTag(FilterTags.COUNT).assertTextEquals("5 cards")
    }

    @Test
    fun nothingIsCountedBeforeTheFirstAnswer() {
        show(InventoryUiState(tab = InventoryTab.CATALOGUE, catalogue = CataloguePane(loading = true)))
        compose.onNodeWithTag(FilterTags.COUNT).assertTextEquals("")
    }

    // ── the sort ────────────────────────────────────────────────────────────

    @Test
    fun theSortIsOfferedOnMyCollection() {
        show(collection(owned = 5))

        compose.onNodeWithTag(FilterTags.SORT).assertIsDisplayed()
        compose.onNodeWithTag(FilterTags.SORT).performClick()
        CollectionSort.entries.forEach {
            compose.onNodeWithTag(FilterTags.sortOption(it)).assertExists()
        }
    }

    @Test
    fun pickingASortReportsIt() {
        show(collection(owned = 5))

        compose.onNodeWithTag(FilterTags.SORT).performClick()
        compose.onNodeWithTag(FilterTags.sortOption(CollectionSort.RARITY)).performClick()
        assertEquals(CollectionSort.RARITY, pickedSort)
    }

    @Test
    fun theCurrentSortIsOnTheButton() {
        show(collection(owned = 5, sort = CollectionSort.OBTAINED))
        compose.onNodeWithTag(FilterTags.SORT).assertTextContains("Obtained", substring = true)
    }

    /**
     * `GET /hamsters` takes no sort at all, and answers 200 while ignoring one
     * — so offering any sort here would be a control that silently does
     * nothing. "Obtained" in particular is meaningless for a card nobody owns.
     */
    @Test
    fun noSortIsOfferedOnTheCatalogue() {
        show(catalogue(items = 50, total = 280))

        compose.onNodeWithTag(FilterTags.SORT).assertDoesNotExist()
        compose.onNodeWithText("Obtained").assertDoesNotExist()
    }

    // ── the two empty states ────────────────────────────────────────────────

    @Test
    fun aFilterMatchingNothingOffersAResetAndNotABooster() {
        show(
            InventoryUiState(
                filters = InventoryFilters(rarity = Rarity.LEGENDARY),
                collection = CollectionPane(loaded = true, totalCards = 280),
            ),
        )

        compose.onNodeWithText("No card matches this filter").assertIsDisplayed()
        compose.onNodeWithTag(InventoryTags.GO_TO_BOOSTER).assertDoesNotExist()

        compose.onNodeWithTag(FilterTags.RESET).performClick()
        assertEquals(1, resets)
    }

    @Test
    fun anEmptyCollectionWithNoFilterStillSendsThePlayerToABooster() {
        show(InventoryUiState(collection = CollectionPane(loaded = true, totalCards = 280)))

        compose.onNodeWithTag(InventoryTags.GO_TO_BOOSTER).assertIsDisplayed()
        compose.onNodeWithTag(FilterTags.RESET).assertDoesNotExist()
    }

    @Test
    fun aFilteredCatalogueThatMatchesNothingAlsoOffersTheReset() {
        show(catalogue(items = 0, total = 0, rarity = Rarity.LEGENDARY))

        compose.onNodeWithText("No card matches this filter").assertIsDisplayed()
        compose.onNodeWithTag(FilterTags.RESET).assertIsDisplayed()
    }
}
