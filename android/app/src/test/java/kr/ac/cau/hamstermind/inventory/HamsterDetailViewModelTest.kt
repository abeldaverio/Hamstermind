package kr.ac.cau.hamstermind.inventory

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
import kr.ac.cau.hamstermind.net.dto.HamsterDto
import kr.ac.cau.hamstermind.net.dto.Rarity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HamsterDetailViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    init {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val id = "card-1"

    private fun card(cardId: String = id, likes: Int? = null, tags: List<String> = emptyList()) = HamsterDto(
        id = cardId,
        name = "Hamster $cardId",
        description = "d",
        artist = "@almarts27",
        imageUrl = "https://example.invalid/$cardId",
        sourceUrl = "https://www.instagram.com/p/$cardId/",
        rarity = Rarity.LEGENDARY,
        likes = likes,
        tags = tags,
    )

    private fun collection(vararg owned: Pair<String, Int>) = ApiResult.Success(
        CollectionDto(
            items = owned.map { (cardId, amount) ->
                CollectionItemDto(card(cardId), amount = amount, firstObtainedAt = "2026-12-01T10:00:00Z")
            },
            totalOwned = owned.size,
            totalCards = 280,
        ),
    )

    private fun vm(
        hamster: suspend (String) -> ApiResult<HamsterDto> = { ApiResult.Success(card()) },
        coll: suspend () -> ApiResult<CollectionDto> = { collection() },
    ) = HamsterDetailViewModel(id, hamster, coll)

    // ── the happy paths ─────────────────────────────────────────────────────

    @Test
    fun anOwnedCardCarriesItsCopyCountAndDate() = runTest(dispatcher) {
        val model = vm(coll = { collection(id to 7) })
        advanceUntilIdle()

        val state = model.state.value
        assertFalse(state.loading)
        assertEquals("Hamster card-1", state.hamster?.name)
        assertEquals(Ownership.Owned(amount = 7, firstObtainedAt = "2026-12-01T10:00:00Z"), state.ownership)
        assertNull(state.error)
    }

    @Test
    fun aCardMissingFromTheCollectionIsNotOwned() = runTest(dispatcher) {
        val model = vm(coll = { collection("someone-else" to 1) })
        advanceUntilIdle()

        assertEquals(Ownership.NotOwned, model.state.value.ownership)
    }

    @Test
    fun theCardAndTheCollectionAreAskedForInParallel() = runTest(dispatcher) {
        val cardStarted = CompletableDeferred<Unit>()
        val collectionStarted = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()

        val model = HamsterDetailViewModel(
            id,
            loadHamster = {
                cardStarted.complete(Unit)
                release.await()
                ApiResult.Success(card())
            },
            loadCollection = {
                collectionStarted.complete(Unit)
                release.await()
                collection(id to 1)
            },
        )
        advanceUntilIdle()

        // Both are in flight before either has answered. Sequential calls
        // would leave the second one unstarted here.
        assertTrue("the card call has not started", cardStarted.isCompleted)
        assertTrue("the collection call has not started", collectionStarted.isCompleted)

        release.complete(Unit)
        advanceUntilIdle()
        assertNotNull(model.state.value.hamster)
    }

    // ── failures ────────────────────────────────────────────────────────────

    @Test
    fun anUnknownIdIsNotFoundAndNotAGenericError() = runTest(dispatcher) {
        val model = vm(hamster = { ApiResult.ApiError(ApiErrorCode.NOT_FOUND, "Not found.", 404) })
        advanceUntilIdle()

        assertEquals(DetailError.NotFound, model.state.value.error)
        assertNull(model.state.value.hamster)
    }

    @Test
    fun aServerErrorKeepsItsStatus() = runTest(dispatcher) {
        val model = vm(hamster = { ApiResult.ApiError(ApiErrorCode.UNKNOWN, "boom", 500) })
        advanceUntilIdle()

        assertEquals(DetailError.Unexpected(500), model.state.value.error)
    }

    @Test
    fun noAnswerAtAllIsServerUnreachable() = runTest(dispatcher) {
        val model = vm(hamster = { ApiResult.NetworkError(ConnectException("down")) })
        advanceUntilIdle()

        assertEquals(DetailError.ServerUnreachable, model.state.value.error)
    }

    /**
     * The point of keeping ownership out of [HamsterDetailUiState.error]: a
     * collection that cannot be read must not take down a card page that
     * loaded perfectly well, and must not be reported as "not owned" either.
     */
    @Test
    fun aFailedCollectionLeavesTheCardReadableAndSaysNothingAboutOwnership() = runTest(dispatcher) {
        val model = vm(coll = { ApiResult.NetworkError(ConnectException("down")) })
        advanceUntilIdle()

        val state = model.state.value
        assertNotNull("the card itself loaded", state.hamster)
        assertNull("no page error", state.error)
        assertNull("ownership is unknown, not NotOwned", state.ownership)
    }

    @Test
    fun retryReloadsAfterAFailure() = runTest(dispatcher) {
        var fail = true
        val model = vm(hamster = {
            if (fail) ApiResult.NetworkError(ConnectException("down")) else ApiResult.Success(card())
        })
        advanceUntilIdle()
        assertEquals(DetailError.ServerUnreachable, model.state.value.error)

        fail = false
        model.retry()
        advanceUntilIdle()

        assertNull(model.state.value.error)
        assertEquals("Hamster card-1", model.state.value.hamster?.name)
    }

    // ── the date helper ─────────────────────────────────────────────────────

    @Test
    fun anUnparsableTimestampGivesNullRatherThanThrowing() {
        assertNotNull(formatObtained("2026-12-01T10:00:00Z"))
        assertNull(formatObtained("not a date"))
        assertNull(formatObtained(""))
    }
}
