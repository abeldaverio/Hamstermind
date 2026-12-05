package kr.ac.cau.hamstermind.inventory

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kr.ac.cau.hamstermind.net.ApiResult
import kr.ac.cau.hamstermind.net.dto.CollectionDto
import kr.ac.cau.hamstermind.net.dto.CollectionItemDto
import kr.ac.cau.hamstermind.net.dto.CollectionSort
import kr.ac.cau.hamstermind.net.dto.HamsterDto
import kr.ac.cau.hamstermind.net.dto.HamsterListDto
import kr.ac.cau.hamstermind.net.dto.Rarity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The filter bar (#48).
 *
 * The thing every test here is really guarding is that a filter is a **new
 * question for the server**, not a narrowing of what is already on screen.
 * The catalogue arrives one page at a time, so a local filter would answer
 * from whatever the player happened to scroll past.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class InventoryFiltersTest {

    private val dispatcher = StandardTestDispatcher()

    init {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** Every `rarity` the catalogue was asked for, in order. */
    private val cataloguePages = mutableListOf<Pair<Int, Rarity?>>()

    /** Every (`rarity`, `sort`) the collection was asked for, in order. */
    private val collectionCalls = mutableListOf<Pair<Rarity?, CollectionSort>>()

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

    /** A catalogue of 280 cards of which 10 are legendary, like the real one. */
    private suspend fun catalogue(page: Int, size: Int, rarity: Rarity?): ApiResult<HamsterListDto> {
        cataloguePages += page to rarity
        val total = if (rarity == Rarity.LEGENDARY) 10 else 280
        val from = (page - 1) * size
        return ApiResult.Success(
            HamsterListDto(
                items = (from until minOf(from + size, total)).map { card(it, rarity ?: Rarity.COMMON) },
                page = page,
                pageSize = size,
                total = total,
            ),
        )
    }

    private suspend fun collection(rarity: Rarity?, sort: CollectionSort): ApiResult<CollectionDto> {
        collectionCalls += rarity to sort
        val owned = if (rarity == Rarity.LEGENDARY) emptyList() else listOf(1, 2, 3)
        return ApiResult.Success(
            CollectionDto(
                items = owned.map { CollectionItemDto(card(it), amount = 1, firstObtainedAt = "2026-12-01T10:00:00Z") },
                totalOwned = owned.size,
                totalCards = 280,
            ),
        )
    }

    private fun vm(savedState: SavedStateHandle = SavedStateHandle()) = InventoryViewModel(
        savedState = savedState,
        loadCollection = ::collection,
        loadCataloguePage = ::catalogue,
            loadMe = { ApiResult.Success(fakeMe()) },
    )

    // ── the filter goes to the server ───────────────────────────────────────

    @Test
    fun aRarityRestartsTheCatalogueAtPageOneAndCarriesTheFilter() = runTest(dispatcher) {
        val model = vm()
        model.selectTab(InventoryTab.CATALOGUE)
        model.onStart()
        advanceUntilIdle()
        model.loadMore()
        advanceUntilIdle()
        assertEquals(listOf(1 to null, 2 to null), cataloguePages)

        model.selectRarity(Rarity.LEGENDARY)
        advanceUntilIdle()

        // Page 1, not page 3: asking for page 3 of a 10-card result is the
        // trap that gives an inexplicably empty grid.
        assertEquals(1 to Rarity.LEGENDARY, cataloguePages.last())
        val pane = model.state.value.catalogue
        assertEquals("the 100 unfiltered cards are gone", 10, pane.items.size)
        assertEquals(10, pane.total)
        assertEquals(10, model.state.value.resultCount)
    }

    @Test
    fun noFilterSendsNoRarityAtAllRatherThanAnEmptyOne() = runTest(dispatcher) {
        val model = vm()
        model.selectTab(InventoryTab.CATALOGUE)
        model.onStart()
        advanceUntilIdle()

        model.selectRarity(Rarity.RARE)
        advanceUntilIdle()
        model.selectRarity(Rarity.RARE) // the same chip again: deselects
        advanceUntilIdle()

        assertNull("`?rarity=` is a 422 from zod, so it must be absent", model.state.value.filters.rarity)
        assertEquals(1 to null, cataloguePages.last())
        assertEquals(280, model.state.value.catalogue.total)
    }

    @Test
    fun theSortReachesTheCollectionCall() = runTest(dispatcher) {
        val model = vm()
        model.onStart()
        advanceUntilIdle()
        assertEquals(null to CollectionSort.NAME, collectionCalls.last())

        model.selectSort(CollectionSort.RARITY)
        advanceUntilIdle()

        assertEquals(null to CollectionSort.RARITY, collectionCalls.last())
    }

    @Test
    fun aFilterChangeRefetchesOnlyTheTabInView() = runTest(dispatcher) {
        val model = vm() // starts on My collection
        model.onStart()
        advanceUntilIdle()
        val cataloguePagesBefore = cataloguePages.size

        model.selectRarity(Rarity.LEGENDARY)
        advanceUntilIdle()

        assertEquals(null to CollectionSort.NAME, collectionCalls.first())
        assertEquals(Rarity.LEGENDARY to CollectionSort.NAME, collectionCalls.last())
        assertEquals("the hidden tab costs no request", cataloguePagesBefore, cataloguePages.size)

        // ...and it is loaded, filtered, the moment the player goes there.
        model.selectTab(InventoryTab.CATALOGUE)
        advanceUntilIdle()
        assertEquals(1 to Rarity.LEGENDARY, cataloguePages.last())
    }

    // ── the race the ticket warns about ─────────────────────────────────────

    /**
     * Two chips tapped in a row, the first answer arriving last. Without the
     * generation check the grid would end up showing the first filter's cards
     * under the second filter's chip.
     */
    @Test
    fun aSlowAnswerUnderTheOldFilterIsDropped() = runTest(dispatcher) {
        val slow = CompletableDeferred<Unit>()
        val model = InventoryViewModel(
            savedState = SavedStateHandle(),
            loadCollection = ::collection,
            loadCataloguePage = { page, size, rarity ->
                if (rarity == Rarity.COMMON) slow.await()
                catalogue(page, size, rarity)
            },
            loadMe = { ApiResult.Success(fakeMe()) },
        )
        model.selectTab(InventoryTab.CATALOGUE)
        model.onStart()
        advanceUntilIdle()

        model.selectRarity(Rarity.COMMON) // hangs
        advanceUntilIdle()
        model.selectRarity(Rarity.LEGENDARY) // answers straight away
        advanceUntilIdle()

        slow.complete(Unit)
        advanceUntilIdle()

        assertEquals(Rarity.LEGENDARY, model.state.value.filters.rarity)
        assertEquals("the stale answer must not land", 10, model.state.value.catalogue.total)
        assertTrue(model.state.value.catalogue.items.all { it.rarity == Rarity.LEGENDARY })
    }

    // ── the empty state and the way out ─────────────────────────────────────

    @Test
    fun aFilterThatMatchesNothingLeavesAnEmptyPaneAndResetBringsItBack() = runTest(dispatcher) {
        val model = vm()
        model.onStart()
        advanceUntilIdle()
        assertEquals(3, model.state.value.collection.items.size)

        model.selectRarity(Rarity.LEGENDARY) // owns none
        advanceUntilIdle()

        val pane = model.state.value.collection
        assertTrue("answered, and empty", pane.isEmpty)
        assertEquals(0, model.state.value.resultCount)

        model.resetFilters()
        advanceUntilIdle()

        assertTrue(model.state.value.filters.isDefault)
        assertEquals(3, model.state.value.collection.items.size)
    }

    @Test
    fun resetClearsTheSortAsWellAsTheRarity() = runTest(dispatcher) {
        val model = vm()
        model.selectSort(CollectionSort.OBTAINED)
        model.selectRarity(Rarity.RARE)
        advanceUntilIdle()

        model.resetFilters()
        advanceUntilIdle()

        assertEquals(InventoryFilters(), model.state.value.filters)
    }

    // ── surviving process death ─────────────────────────────────────────────

    @Test
    fun theFilterAndTheSortComeBackFromTheSavedStateHandle() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val first = vm(handle)
        first.selectTab(InventoryTab.CATALOGUE)
        first.selectRarity(Rarity.ULTRA_RARE)
        first.selectSort(CollectionSort.OBTAINED)
        advanceUntilIdle()

        // The process was killed and the screen rebuilt from the same handle.
        val restored = vm(handle)

        assertEquals(Rarity.ULTRA_RARE, restored.state.value.filters.rarity)
        assertEquals(CollectionSort.OBTAINED, restored.state.value.filters.sort)
        assertEquals(InventoryTab.CATALOGUE, restored.state.value.tab)
    }

    @Test
    fun aHandleHoldingAValueThisVersionDoesNotKnowFallsBackInsteadOfCrashing() {
        // A filter written by an older build, whose enum constant is gone.
        val handle = SavedStateHandle(mapOf("inventory_rarity" to "MYTHIC", "inventory_sort" to "PRICE"))

        val model = vm(handle)

        assertNull(model.state.value.filters.rarity)
        assertEquals(CollectionSort.NAME, model.state.value.filters.sort)
    }
}
