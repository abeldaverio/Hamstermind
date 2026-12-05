package kr.ac.cau.hamstermind.inventory

import androidx.lifecycle.SavedStateHandle
import java.net.ConnectException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kr.ac.cau.hamstermind.net.ApiErrorCode
import kr.ac.cau.hamstermind.net.ApiResult
import kr.ac.cau.hamstermind.net.dto.CollectionDto
import kr.ac.cau.hamstermind.net.dto.CollectionItemDto
import kr.ac.cau.hamstermind.net.dto.CollectionSort
import kr.ac.cau.hamstermind.net.dto.HamsterDto
import kr.ac.cau.hamstermind.net.dto.HamsterListDto
import kr.ac.cau.hamstermind.net.dto.Rarity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The pagination and the failure handling, with no Retrofit and no device: the
 * ViewModel takes its two calls as function values precisely so these can be
 * plain lambdas.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class InventoryViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    init {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    // ── fixtures ────────────────────────────────────────────────────────────

    private fun card(id: Int) = HamsterDto(
        id = "card-$id",
        name = "Hamster $id",
        description = "d",
        artist = "@almarts27",
        imageUrl = "https://example.invalid/$id",
        sourceUrl = "https://www.instagram.com/p/$id/",
        rarity = Rarity.COMMON,
        likes = null,
        tags = emptyList(),
    )

    /** A catalogue of [total] cards, served [CATALOGUE_PAGE_SIZE] at a time. */
    private fun catalogueOf(total: Int): suspend (Int, Int, Rarity?) -> ApiResult<HamsterListDto> = { page, size, _ ->
        val from = (page - 1) * size
        ApiResult.Success(
            HamsterListDto(
                items = (from until minOf(from + size, total)).map { card(it) },
                page = page,
                pageSize = size,
                total = total,
            ),
        )
    }

    private fun collectionOf(vararg ids: Int) = ApiResult.Success(
        CollectionDto(
            items = ids.map { CollectionItemDto(card(it), amount = 1, firstObtainedAt = "2026-12-01T10:00:00Z") },
            totalOwned = ids.size,
            totalCards = 280,
        ),
    )

    private val emptyCollection: suspend (Rarity?, CollectionSort) -> ApiResult<CollectionDto> = { _, _ -> collectionOf() }

    private fun vm(
        collection: suspend (Rarity?, CollectionSort) -> ApiResult<CollectionDto> = emptyCollection,
        catalogue: suspend (Int, Int, Rarity?) -> ApiResult<HamsterListDto> = catalogueOf(0),
        savedState: SavedStateHandle = SavedStateHandle(),
    ) = InventoryViewModel(
        savedState = savedState,
        loadCollection = collection,
        loadCataloguePage = catalogue,
            loadMe = { ApiResult.Success(fakeMe()) },
    )

    // ── first load ──────────────────────────────────────────────────────────

    @Test
    fun onStart_loadsTheCollectionAndTheFirstCataloguePage() = runTest(dispatcher) {
        val model = vm(collection = { _, _ -> collectionOf(1, 2, 3) }, catalogue = catalogueOf(120))

        model.onStart()
        advanceUntilIdle()

        val state = model.state.value
        assertEquals(3, state.collection.items.size)
        assertTrue(state.collection.loaded)
        assertEquals(280, state.collection.totalCards)
        assertEquals(CATALOGUE_PAGE_SIZE, state.catalogue.items.size)
        assertEquals(1, state.catalogue.pagesLoaded)
        assertEquals(120, state.catalogue.total)
        assertFalse(state.catalogue.endReached)
    }

    @Test
    fun anEmptyCollectionIsEmptyAndNotJustUnloaded() = runTest(dispatcher) {
        val model = vm()

        // Before any answer, "empty" must be false: nothing has been asked yet.
        assertFalse(model.state.value.collection.isEmpty)

        model.onStart()
        advanceUntilIdle()

        assertTrue(model.state.value.collection.isEmpty)
    }

    // ── pagination ──────────────────────────────────────────────────────────

    @Test
    fun scrollingLoadsEveryPageAndThenStops() = runTest(dispatcher) {
        var requested = 0
        val model = vm(catalogue = { page, size, _ -> requested++; catalogueOf(120)(page, size, null) })

        model.onStart()
        advanceUntilIdle()

        // 50, 100, then a short page of 20: three requests for 120 cards.
        repeat(5) {
            model.loadMore()
            advanceUntilIdle()
        }

        val pane = model.state.value.catalogue
        assertEquals(120, pane.items.size)
        assertEquals(120, pane.total)
        assertTrue(pane.endReached)
        assertFalse(pane.canLoadMore)
        // The two extra loadMore() calls after the end must not have gone out.
        assertEquals(3, requested)
    }

    @Test
    fun aShortLastPageMarksTheCatalogueExhausted() = runTest(dispatcher) {
        // 60 cards: a full page of 50 and a short one of 10.
        val model = vm(catalogue = catalogueOf(60))

        model.onStart()
        advanceUntilIdle()
        model.loadMore()
        advanceUntilIdle()

        assertTrue(model.state.value.catalogue.exhausted)
        assertEquals(60, model.state.value.catalogue.items.size)
    }

    @Test
    fun twoLoadMoreCallsInTheSameFrameFetchOnePage() = runTest(dispatcher) {
        var requested = 0
        val gate = CompletableDeferred<Unit>()
        val model = InventoryViewModel(
            savedState = SavedStateHandle(),
            loadCollection = emptyCollection,
            loadCataloguePage = { page, size, _ ->
                requested++
                if (page == 2) gate.await()
                catalogueOf(200)(page, size, null)
            },
            loadMe = { ApiResult.Success(fakeMe()) },
        )

        model.onStart()
        advanceUntilIdle()
        assertEquals(1, requested)

        // Two scroll frames in a row, before page 2 has answered. `loadingMore`
        // has not been observed yet by the second call, so only the in-flight
        // job can stop it.
        model.loadMore()
        model.loadMore()
        advanceUntilIdle()
        assertEquals(2, requested)

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(100, model.state.value.catalogue.items.size)
    }

    @Test
    fun aPageThatRepeatsCardsAddsNothingAndStops() = runTest(dispatcher) {
        // A server that always answers with the same 50 cards while claiming
        // there are 200. Without the `exhausted` flag the grid would ask for
        // the next page forever: items.size would never reach total.
        var requested = 0
        val model = InventoryViewModel(
            savedState = SavedStateHandle(),
            loadCollection = emptyCollection,
            loadCataloguePage = { page, size, _ ->
                requested++
                ApiResult.Success(
                    HamsterListDto(items = (0 until size).map { card(it) }, page = page, pageSize = size, total = 200),
                )
            },
            loadMe = { ApiResult.Success(fakeMe()) },
        )

        model.onStart()
        advanceUntilIdle()
        repeat(4) {
            model.loadMore()
            advanceUntilIdle()
        }

        val pane = model.state.value.catalogue
        assertEquals(CATALOGUE_PAGE_SIZE, pane.items.size)
        assertTrue(pane.exhausted)
        assertTrue(pane.endReached)
        // Page 1, then page 2 which added nothing. The three later calls stop.
        assertEquals(2, requested)
    }

    // ── failures ────────────────────────────────────────────────────────────

    @Test
    fun aFailedFirstPageShowsTheErrorAndRetryRecovers() = runTest(dispatcher) {
        var fail = true
        val model = vm(
            catalogue = { page, size, _ ->
                if (fail) ApiResult.NetworkError(ConnectException("down")) else catalogueOf(60)(page, size, null)
            },
        )

        model.onStart()
        advanceUntilIdle()
        assertEquals(InventoryError.ServerUnreachable, model.state.value.catalogue.error)
        assertTrue(model.state.value.catalogue.items.isEmpty())

        fail = false
        model.selectTab(InventoryTab.CATALOGUE)
        model.retry()
        advanceUntilIdle()

        val pane = model.state.value.catalogue
        assertNull(pane.error)
        assertEquals(CATALOGUE_PAGE_SIZE, pane.items.size)
        assertEquals(1, pane.pagesLoaded)
    }

    @Test
    fun aFailedLaterPageKeepsThePagesAlreadyLoaded() = runTest(dispatcher) {
        var failPageTwo = true
        val model = vm(
            catalogue = { page, size, _ ->
                if (page == 2 && failPageTwo) ApiResult.NetworkError(ConnectException("down"))
                else catalogueOf(120)(page, size, null)
            },
        )

        model.onStart()
        advanceUntilIdle()
        model.loadMore()
        advanceUntilIdle()

        var pane = model.state.value.catalogue
        // The point of the whole data-class-not-sealed-state decision.
        assertEquals(CATALOGUE_PAGE_SIZE, pane.items.size)
        assertEquals(1, pane.pagesLoaded)
        assertEquals(InventoryError.ServerUnreachable, pane.error)
        // Pagination is disarmed until Retry: scrolling must not hammer a
        // server that just refused.
        assertFalse(pane.canLoadMore)

        failPageTwo = false
        model.selectTab(InventoryTab.CATALOGUE)
        model.retry()
        advanceUntilIdle()

        pane = model.state.value.catalogue
        assertNull(pane.error)
        assertEquals(2, pane.pagesLoaded)
        assertEquals(100, pane.items.size)
    }

    @Test
    fun aServerErrorKeepsItsHttpStatus() = runTest(dispatcher) {
        val model = vm(
            collection = { _, _ -> ApiResult.ApiError(ApiErrorCode.UNKNOWN, "Internal Server Error", 500) },
        )

        model.onStart()
        advanceUntilIdle()

        assertEquals(InventoryError.Unexpected(500), model.state.value.collection.error)
    }

    @Test
    fun aFailedCollectionRefreshKeepsTheCardsOnScreen() = runTest(dispatcher) {
        var fail = false
        val model = vm(
            collection = { _, _ -> if (fail) ApiResult.NetworkError(ConnectException("down")) else collectionOf(1, 2, 3) },
        )

        model.onStart()
        advanceUntilIdle()
        assertEquals(3, model.state.value.collection.items.size)

        fail = true
        model.onStart()
        advanceUntilIdle()

        val pane = model.state.value.collection
        assertEquals(InventoryError.ServerUnreachable, pane.error)
        assertEquals(3, pane.items.size)
        assertFalse(pane.loading)
    }

    // ── tabs ────────────────────────────────────────────────────────────────

    @Test
    fun theCatalogueIsNotReloadedOnEveryReturnToTheScreen() = runTest(dispatcher) {
        var catalogueCalls = 0
        var collectionCalls = 0
        val model = InventoryViewModel(
            savedState = SavedStateHandle(),
            loadCollection = { _, _ -> collectionCalls++; collectionOf(1) },
            loadCataloguePage = { page, size, _ -> catalogueCalls++; catalogueOf(120)(page, size, null) },
            loadMe = { ApiResult.Success(fakeMe()) },
        )

        model.onStart()
        advanceUntilIdle()
        model.onStart()
        advanceUntilIdle()
        model.onStart()
        advanceUntilIdle()

        // The collection changes when a pack is opened, so it is re-read.
        assertEquals(3, collectionCalls)
        // The 280 seeded cards do not move while the app is open.
        assertEquals(1, catalogueCalls)
    }

    @Test
    fun switchingToAnAlreadyLoadedTabDoesNotRefetch() = runTest(dispatcher) {
        var catalogueCalls = 0
        val model = InventoryViewModel(
            savedState = SavedStateHandle(),
            loadCollection = emptyCollection,
            loadCataloguePage = { page, size, _ -> catalogueCalls++; catalogueOf(120)(page, size, null) },
            loadMe = { ApiResult.Success(fakeMe()) },
        )

        model.onStart()
        advanceUntilIdle()
        assertEquals(1, catalogueCalls)

        model.selectTab(InventoryTab.CATALOGUE)
        advanceUntilIdle()
        model.selectTab(InventoryTab.COLLECTION)
        advanceUntilIdle()
        model.selectTab(InventoryTab.CATALOGUE)
        advanceUntilIdle()

        assertEquals(InventoryTab.CATALOGUE, model.state.value.tab)
        assertEquals(1, catalogueCalls)
    }

    // ── the de-duplication helper ───────────────────────────────────────────

    @Test
    fun plusNewDropsTheIdsAlreadyHeld() {
        val held = listOf(card(1), card(2))

        assertEquals(
            listOf("card-1", "card-2", "card-3"),
            held.plusNew(listOf(card(2), card(3))).map { it.id },
        )
        assertEquals(2, held.plusNew(listOf(card(1), card(2))).size)
    }
}
