package kr.ac.cau.hamstermind.inventory

import androidx.lifecycle.SavedStateHandle
import java.net.ConnectException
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Duplicates and completion (#50).
 *
 * The thread running through these: **completion is the database's number and
 * the copies are not the same thing as the cards**. Both halves have a way of
 * going wrong that looks plausible on screen.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class InventoryCompletionTest {

    private val dispatcher = StandardTestDispatcher()

    init {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val collectionCalls = mutableListOf<Rarity?>()
    private var meCalls = 0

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

    /** Three cards held in 1, 7 and 2 copies: 3 distinct, 10 in hand. */
    private val held = listOf(1 to 1, 2 to 7, 3 to 2)

    private suspend fun collection(rarity: Rarity?, sort: CollectionSort): ApiResult<CollectionDto> {
        collectionCalls += rarity
        // A filtered read returns fewer rows, which is exactly the trap: its
        // amounts must not become the header's copy count.
        val rows = if (rarity == null) held else listOf(1 to 1)
        return ApiResult.Success(
            CollectionDto(
                items = rows.map { (id, amount) ->
                    CollectionItemDto(card(id), amount = amount, firstObtainedAt = "2026-12-01T10:00:00Z")
                },
                // Unfiltered by design server-side, whatever the filter.
                totalOwned = held.size,
                totalCards = 280,
            ),
        )
    }

    private suspend fun catalogue(page: Int, size: Int, rarity: Rarity?) = ApiResult.Success(
        HamsterListDto(items = listOf(card(1), card(9)), page = page, pageSize = size, total = 2),
    )

    private fun vm(me: suspend () -> ApiResult<kr.ac.cau.hamstermind.net.dto.MeDto> = {
        meCalls++
        ApiResult.Success(fakeMe(owned = 3, total = 280, percent = 1.1, common = 3 to 145))
    }) = InventoryViewModel(
        savedState = SavedStateHandle(),
        loadCollection = ::collection,
        loadCataloguePage = ::catalogue,
        loadMe = me,
    )

    // ── completion comes from the server ────────────────────────────────────

    @Test
    fun theHeaderCarriesTheServersFiguresUntouched() = runTest(dispatcher) {
        val model = vm()
        model.onStart()
        advanceUntilIdle()

        val completion = model.state.value.progress.completion
        assertNotNull(completion)
        assertEquals(3, completion!!.owned)
        assertEquals(280, completion.total)
        assertEquals(1.1, completion.percent, 0.0001)
        assertEquals(10, completion.byRarity.legendary.total)
    }

    /**
     * The pitfall the ticket names first: counting the items on screen. With
     * pagination that is the count of a page, and here the catalogue holds 2
     * cards while the player owns 3 of 280.
     */
    @Test
    fun completionIsNotTheNumberOfItemsLoaded() = runTest(dispatcher) {
        val model = vm()
        model.selectTab(InventoryTab.CATALOGUE)
        model.onStart()
        advanceUntilIdle()

        assertEquals(2, model.state.value.catalogue.items.size)
        assertEquals(3, model.state.value.progress.completion?.owned)
    }

    @Test
    fun comingBackToTheScreenAsksForTheCompletionAgain() = runTest(dispatcher) {
        val model = vm()
        model.onStart()
        advanceUntilIdle()
        assertEquals(1, meCalls)

        // The player opened a booster and came back.
        model.onStart()
        advanceUntilIdle()

        assertEquals("a pack just changed it", 2, meCalls)
    }

    @Test
    fun aFailedMeLeavesTheFiguresThatWereThere() = runTest(dispatcher) {
        var fail = false
        val model = vm(me = {
            if (fail) ApiResult.NetworkError(ConnectException("down"))
            else ApiResult.Success(fakeMe(owned = 3, percent = 1.1))
        })
        model.onStart()
        advanceUntilIdle()

        fail = true
        model.onStart()
        advanceUntilIdle()

        assertEquals("not blanked", 3, model.state.value.progress.completion?.owned)
    }

    // ── distinct cards vs copies ────────────────────────────────────────────

    @Test
    fun copiesAreSummedAndStayApartFromTheCardCount() = runTest(dispatcher) {
        val model = vm()
        model.onStart()
        advanceUntilIdle()

        val state = model.state.value
        assertEquals("1 + 7 + 2", 10, state.progress.totalCopies)
        assertEquals("distinct cards", 3, state.progress.completion?.owned)
        assertTrue("copies can only exceed cards", state.progress.totalCopies >= state.progress.completion!!.owned)
    }

    /**
     * The one that matters. A rarity filter narrows the pane, and the
     * filtered rows carry only some of the amounts — but the header speaks
     * for the whole collection.
     */
    @Test
    fun aFilterNarrowsTheGridWithoutNarrowingTheHeader() = runTest(dispatcher) {
        val model = vm()
        model.onStart()
        advanceUntilIdle()

        model.selectRarity(Rarity.COMMON)
        advanceUntilIdle()

        val state = model.state.value
        assertEquals("the pane is filtered", 1, state.collection.items.size)
        assertEquals("the copies are not", 10, state.progress.totalCopies)
        assertEquals("nor are the owned ids", setOf("card-1", "card-2", "card-3"), state.progress.ownedIds)
        assertTrue("the unfiltered read still happened", collectionCalls.contains(null))
    }

    @Test
    fun theUnfilteredCaseStillCostsOneCollectionRequest() = runTest(dispatcher) {
        val model = vm()
        model.onStart()
        advanceUntilIdle()

        // One call, with no rarity: it is both the pane and the progress.
        assertEquals(listOf<Rarity?>(null), collectionCalls)
        assertEquals(3, model.state.value.collection.items.size)
        assertEquals(10, model.state.value.progress.totalCopies)
    }

    // ── the owned set the catalogue needs ───────────────────────────────────

    @Test
    fun theOwnedSetIsWhatTellsCatalogueCardsApart() = runTest(dispatcher) {
        val model = vm()
        model.selectTab(InventoryTab.CATALOGUE)
        model.onStart()
        advanceUntilIdle()

        val owned = model.state.value.progress.ownedIds
        // The catalogue holds card-1 (owned) and card-9 (not).
        assertTrue("card-1" in owned)
        assertFalse("card-9" in owned)
    }
}
