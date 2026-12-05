package kr.ac.cau.hamstermind.inventory

import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.SavedStateHandle
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.test.ext.junit.runners.AndroidJUnit4
import kr.ac.cau.hamstermind.net.ApiResult
import kr.ac.cau.hamstermind.net.dto.CollectionDto
import kr.ac.cau.hamstermind.net.dto.HamsterDto
import kr.ac.cau.hamstermind.net.dto.HamsterListDto
import kr.ac.cau.hamstermind.net.dto.Rarity
import kr.ac.cau.hamstermind.ui.theme.HamstermindTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The scroll criteria of #47, on a device, through the real ViewModel and the
 * real grid — but against a catalogue served from memory rather than the API.
 *
 * The seeded catalogue is what matters here (280 cards, 6 pages), not the
 * network: a test that fetched 280 Instagram images would measure the CDN. The
 * cards carry no image URL, so Coil draws the placeholder and the scroll
 * measures the grid.
 */
@RunWith(AndroidJUnit4::class)
class InventoryPaginationTest {

    @get:Rule
    val compose = createComposeRule()

    private val totalCards = 280

    private fun card(i: Int) = HamsterDto(
        id = "card-$i",
        name = "Hamster $i",
        description = "d",
        artist = "@almarts27",
        imageUrl = "",
        sourceUrl = "https://www.instagram.com/p/$i/",
        rarity = Rarity.entries[i % Rarity.entries.size],
        likes = null,
        tags = emptyList(),
    )

    private var pagesRequested = 0

    private fun start(): InventoryViewModel {
        val model = InventoryViewModel(
            savedState = SavedStateHandle(),
            loadCollection = { _, _ -> ApiResult.Success(CollectionDto(emptyList(), 0, totalCards)) },
            loadCataloguePage = { page, size, _ ->
                pagesRequested++
                val from = (page - 1) * size
                ApiResult.Success(
                    HamsterListDto(
                        items = (from until minOf(from + size, totalCards)).map { card(it) },
                        page = page,
                        pageSize = size,
                        total = totalCards,
                    ),
                )
            },
            loadMe = { ApiResult.Success(fakeMe()) },
        )
        compose.setContent {
            val state by model.state.collectAsState()
            HamstermindTheme {
                InventoryScreen(
                    state = state,
                    onSelectTab = model::selectTab,
                    onSelectRarity = model::selectRarity,
                    onSelectSort = model::selectSort,
                    onResetFilters = model::resetFilters,
                    onLoadMore = model::loadMore,
                    onRetry = model::retry,
                    onBack = {},
                    onGoToBooster = {},
                    onOpenCard = {},
                )
            }
        }
        model.onStart()
        compose.onNodeWithTag(InventoryTags.TAB_CATALOGUE).performClick()
        compose.waitForIdle()
        return model
    }

    @Test
    fun scrollingToTheEndLoadsAll280CardsAndThenStopsAsking() {
        val model = start()

        // Scroll in jumps towards the end of what is loaded. Pagination is
        // driven by the grid's visible window, so this is the real path, not a
        // loop of loadMore() calls.
        var guard = 0
        while (model.state.value.catalogue.items.size < totalCards && guard++ < 40) {
            val loaded = model.state.value.catalogue.items.size
            compose.onNodeWithTag(InventoryTags.GRID).performScrollToIndex(loaded - 1)
            compose.waitUntil(10_000) {
                model.state.value.catalogue.items.size > loaded || model.state.value.catalogue.endReached
            }
            compose.waitForIdle()
        }

        val pane = model.state.value.catalogue
        assertEquals(totalCards, pane.items.size)
        assertTrue("every card must have a distinct id", pane.items.map { it.id }.toSet().size == totalCards)
        assertTrue("the grid must know it has reached the end", pane.endReached)

        // 280 cards in pages of 50 is exactly 6 requests. More than that means
        // a page was asked for twice; fewer is impossible.
        assertEquals(6, pagesRequested)

        // Scrolling on past the end must not ask for a seventh page.
        compose.onNodeWithTag(InventoryTags.GRID).performScrollToIndex(totalCards - 1)
        compose.waitForIdle()
        assertEquals(6, pagesRequested)
    }

    @Test
    fun scrollingToTheEndAndBackLeavesTheGridIntact() {
        val model = start()

        var guard = 0
        while (model.state.value.catalogue.items.size < totalCards && guard++ < 40) {
            val loaded = model.state.value.catalogue.items.size
            compose.onNodeWithTag(InventoryTags.GRID).performScrollToIndex(loaded - 1)
            compose.waitUntil(10_000) {
                model.state.value.catalogue.items.size > loaded || model.state.value.catalogue.endReached
            }
            compose.waitForIdle()
        }

        // Back to the top and down again: the criterion is "no crash, no
        // OutOfMemoryError, no blank page". A duplicate key or a recycling bug
        // throws here rather than showing up as a glitch.
        compose.onNodeWithTag(InventoryTags.GRID).performScrollToIndex(0)
        compose.waitForIdle()
        compose.onNodeWithTag(InventoryTags.GRID).performScrollToIndex(totalCards - 1)
        compose.waitForIdle()
        compose.onNodeWithTag(InventoryTags.GRID).performScrollToIndex(0)
        compose.waitForIdle()

        assertEquals(totalCards, model.state.value.catalogue.items.size)
        assertEquals(6, pagesRequested)
    }
}
