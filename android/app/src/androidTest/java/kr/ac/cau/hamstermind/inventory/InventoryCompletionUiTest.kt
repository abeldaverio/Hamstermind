package kr.ac.cau.hamstermind.inventory

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import kr.ac.cau.hamstermind.net.dto.CollectionItemDto
import kr.ac.cau.hamstermind.net.dto.HamsterDto
import kr.ac.cau.hamstermind.net.dto.Rarity
import kr.ac.cau.hamstermind.ui.theme.HamstermindTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InventoryCompletionUiTest {

    @get:Rule
    val compose = createComposeRule()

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

    private fun show(state: InventoryUiState) = compose.setContent {
        HamstermindTheme {
            InventoryScreen(
                state = state,
                onSelectTab = {},
                onSelectRarity = {},
                onSelectSort = {},
                onResetFilters = {},
                onLoadMore = {},
                onRetry = {},
                onBack = {},
                onGoToBooster = {},
                onOpenCard = {},
            )
        }
    }

    /** The real figures of the dev account: 47 distinct cards, 50 copies. */
    private fun progress(
        owned: Int = 47,
        total: Int = 280,
        percent: Double = 16.8,
        copies: Int = 50,
        ownedIds: Set<String> = emptySet(),
    ) = Progress(
        completion = fakeMe(
            owned = owned,
            total = total,
            percent = percent,
            common = 29 to 145,
            rare = 13 to 86,
            ultraRare = 5 to 39,
            legendary = 0 to 10,
        ).completion,
        ownedIds = ownedIds,
        totalCopies = copies,
    )

    private fun collection(vararg amounts: Int) = InventoryUiState(
        progress = progress(),
        collection = CollectionPane(
            items = amounts.mapIndexed { i, amount ->
                CollectionItemDto(card(i + 1), amount = amount, firstObtainedAt = "2026-12-01T10:00:00Z")
            },
            totalOwned = amounts.size,
            totalCards = 280,
            loaded = true,
        ),
    )

    // ── the header ──────────────────────────────────────────────────────────

    @Test
    fun theHeaderReadsOwnedOverTotalAndAPercentageWithOneDecimal() {
        show(collection(1))
        compose.onNodeWithTag(CompletionTags.OVERALL).assertTextEquals("47 / 280 — 16.8%")
    }

    @Test
    fun aRoundPercentageStillShowsItsDecimal() {
        // 17 would be ambiguous next to "16.8"; the column must not jump.
        show(InventoryUiState(progress = progress(percent = 17.0), collection = CollectionPane(loaded = true)))
        compose.onNodeWithTag(CompletionTags.OVERALL).assertTextContains("17.0", substring = true)
    }

    /**
     * The "612 / 280" the ticket warns about: the two figures mean different
     * things and are shown as two labelled figures, never added together.
     */
    @Test
    fun theCardsAndTheCopiesAreTwoLabelledFigures() {
        show(collection(1, 7, 2))
        compose.onNodeWithTag(CompletionTags.COPIES).assertTextEquals("47 different cards · 50 cards in total")
    }

    @Test
    fun allFourRaritiesAppearIncludingOneAtZero() {
        show(collection(1))

        Rarity.entries.forEach { compose.onNodeWithTag(CompletionTags.rarityRow(it)).assertExists() }
        compose.onNodeWithTag(CompletionTags.rarityRow(Rarity.LEGENDARY)).assertTextContains("0 / 10")
        compose.onNodeWithTag(CompletionTags.rarityRow(Rarity.COMMON)).assertTextContains("29 / 145")
    }

    @Test
    fun thereIsNoHeaderBeforeTheFiguresArrive() {
        show(InventoryUiState(collection = CollectionPane(loading = true)))
        compose.onNodeWithTag(CompletionTags.HEADER).assertDoesNotExist()
    }

    @Test
    fun aCompleteCollectionDoesNotOverflowTheBar() {
        // Nothing should ever produce this, which is why it is worth pinning:
        // the bar takes a fraction, and a fraction above 1 draws past the end.
        show(InventoryUiState(progress = progress(owned = 300, total = 280, percent = 100.0)))
        compose.onNodeWithTag(CompletionTags.BAR).assertIsDisplayed()
        compose.onNodeWithTag(CompletionTags.OVERALL).assertTextContains("100.0", substring = true)
    }

    // ── duplicates on the cells ─────────────────────────────────────────────

    @Test
    fun aCardHeldSevenTimesSaysSo() {
        show(collection(7))
        compose.onNodeWithTag(InventoryTags.count("card-1")).assertTextEquals("×7")
    }

    @Test
    fun aSingleCopyCarriesNoBadgeAtAll() {
        show(collection(1))
        compose.onNodeWithTag(InventoryTags.count("card-1")).assertDoesNotExist()
        compose.onNodeWithText("×1").assertDoesNotExist()
    }

    @Test
    fun onlyTheDuplicatesAreMarkedInAMixedGrid() {
        show(collection(1, 7, 2))

        compose.onNodeWithTag(InventoryTags.count("card-1")).assertDoesNotExist()
        compose.onNodeWithTag(InventoryTags.count("card-2")).assertTextEquals("×7")
        compose.onNodeWithTag(InventoryTags.count("card-3")).assertTextEquals("×2")
    }

    // ── owned vs missing on the catalogue ───────────────────────────────────

    @Test
    fun aCatalogueCardNotOwnedIsLabelledAndAnOwnedOneIsNot() {
        show(
            InventoryUiState(
                tab = InventoryTab.CATALOGUE,
                progress = progress(ownedIds = setOf("card-1")),
                catalogue = CataloguePane(
                    items = listOf(card(1), card(2)),
                    pagesLoaded = 1,
                    total = 2,
                    exhausted = true,
                ),
            ),
        )

        compose.onNodeWithTag(InventoryTags.notOwned("card-1")).assertDoesNotExist()
        compose.onNodeWithTag(InventoryTags.notOwned("card-2")).assertIsDisplayed()
    }

    /**
     * The count badge belongs to My collection: the catalogue has no amounts,
     * and every card there would otherwise look owned.
     */
    @Test
    fun theCatalogueNeverShowsACountBadge() {
        show(
            InventoryUiState(
                tab = InventoryTab.CATALOGUE,
                progress = progress(ownedIds = setOf("card-1")),
                catalogue = CataloguePane(items = listOf(card(1)), pagesLoaded = 1, total = 1, exhausted = true),
            ),
        )

        compose.onNodeWithTag(InventoryTags.count("card-1")).assertDoesNotExist()
    }
}
