package kr.ac.cau.hamstermind.profile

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
import kr.ac.cau.hamstermind.net.dto.HamsterDto
import kr.ac.cau.hamstermind.net.dto.PublicProfileDto
import kr.ac.cau.hamstermind.net.dto.Rarity
import kr.ac.cau.hamstermind.net.dto.ShowcaseDto
import kr.ac.cau.hamstermind.net.dto.ShowcaseSlotDto
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PublicProfileViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    init {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val asked = mutableListOf<String>()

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

    private fun profile(
        pseudo: String = "demo",
        slots: List<ShowcaseSlotDto> = emptyList(),
        score: Int = 0,
        title: String? = "The best nine",
    ) = PublicProfileDto(
        pseudo = pseudo,
        createdAt = "2026-11-18T09:12:00.000Z",
        completionPercent = 41.7,
        showcase = ShowcaseDto(title = title, slots = slots, score = score),
    )

    private fun viewModel(
        result: () -> ApiResult<PublicProfileDto> = { ApiResult.Success(profile()) },
    ) = PublicProfileViewModel(loadProfile = { pseudo -> asked += pseudo; result() })

    @Test
    fun nothingIsLookedUpBeforeAPseudoIsTyped() {
        val vm = viewModel()
        assertEquals(PublicProfileUiState.Idle, vm.state.value)
        assertEquals("", vm.query.value)
        assertTrue(asked.isEmpty())
    }

    @Test
    fun aFoundPlayerCarriesPseudoDateCompletionTitleAndScore() = runTest(dispatcher) {
        val vm = viewModel {
            ApiResult.Success(
                profile(
                    slots = listOf(ShowcaseSlotDto(1, card(1)), ShowcaseSlotDto(5, card(2, Rarity.LEGENDARY))),
                    score = 31,
                ),
            )
        }
        vm.onQueryChange("demo")
        vm.search()
        advanceUntilIdle()

        val content = vm.state.value as PublicProfileUiState.Content
        assertEquals("demo", content.pseudo)
        assertEquals("2026-11-18T09:12:00.000Z", content.createdAt)
        assertEquals(41.7, content.completionPercent, 0.001)
        assertEquals("The best nine", content.showcaseTitle)
        assertEquals(31, content.score)
        assertTrue(content.hasShowcase)
    }

    /**
     * The same pitfall as the owner's profile: the API answers a sparse list
     * and the grid is positional, so a lone card at 5 must not end up at 1.
     */
    @Test
    fun theSlotsAreKeyedByPositionNotByOrder() = runTest(dispatcher) {
        val vm = viewModel {
            ApiResult.Success(profile(slots = listOf(ShowcaseSlotDto(5, card(42)), ShowcaseSlotDto(9, card(7)))))
        }
        vm.onQueryChange("demo")
        vm.search()
        advanceUntilIdle()

        val slots = (vm.state.value as PublicProfileUiState.Content).slots
        assertEquals(setOf(5, 9), slots.keys)
        assertEquals("card-42", slots[5]?.id)
        assertEquals("card-7", slots[9]?.id)
    }

    @Test
    fun aPlayerWithoutAShowcaseIsContentWithNoSlots() = runTest(dispatcher) {
        val vm = viewModel { ApiResult.Success(profile(slots = emptyList(), score = 0, title = null)) }
        vm.onQueryChange("demo")
        vm.search()
        advanceUntilIdle()

        val content = vm.state.value as PublicProfileUiState.Content
        assertFalse(content.hasShowcase)
        assertEquals(0, content.score)
        // Not an error state: the player exists, their nine cells are simply
        // empty, which is exactly what the screen has to show.
        assertTrue(content.slots.isEmpty())
    }

    @Test
    fun anUnknownPseudoIsNotFoundAndNotAnError() = runTest(dispatcher) {
        val vm = viewModel { ApiResult.ApiError(ApiErrorCode.NOT_FOUND, "no such user", 404) }
        vm.onQueryChange("nobody")
        vm.search()
        advanceUntilIdle()

        assertEquals(PublicProfileUiState.NotFound, vm.state.value)
    }

    /**
     * `leo dev` could never have been registered — the character set forbids
     * the space — so the server validates the path parameter and answers 422.
     * Telling the player "no player has this pseudo" would be an answer to a
     * question that was never asked.
     */
    @Test
    fun anUnregistrablePseudoIsReportedAsInvalidNotAsNotFound() = runTest(dispatcher) {
        val vm = viewModel { ApiResult.ApiError(ApiErrorCode.VALIDATION_ERROR, "too short", 422) }
        vm.onQueryChange("ab")
        vm.search()
        advanceUntilIdle()

        assertEquals(PublicProfileUiState.InvalidPseudo, vm.state.value)
    }

    @Test
    fun aNetworkFailureIsUnreachableAndRetryAsksAgain() = runTest(dispatcher) {
        var fail = true
        val vm = viewModel {
            if (fail) ApiResult.NetworkError(ConnectException("down")) else ApiResult.Success(profile())
        }
        vm.onQueryChange("demo")
        vm.search()
        advanceUntilIdle()
        assertEquals(PublicProfileUiState.Unreachable, vm.state.value)

        fail = false
        vm.retry()
        advanceUntilIdle()

        assertTrue(vm.state.value is PublicProfileUiState.Content)
        assertEquals(listOf("demo", "demo"), asked)
    }

    @Test
    fun anUnexpectedStatusIsReportedWithItsNumber() = runTest(dispatcher) {
        val vm = viewModel { ApiResult.ApiError(ApiErrorCode.INTERNAL_ERROR, "boom", 500) }
        vm.onQueryChange("demo")
        vm.search()
        advanceUntilIdle()

        assertEquals(PublicProfileUiState.Failed(500), vm.state.value)
    }

    @Test
    fun retryBeforeAnySearchDoesNothing() = runTest(dispatcher) {
        val vm = viewModel()
        vm.retry()
        advanceUntilIdle()

        assertEquals(PublicProfileUiState.Idle, vm.state.value)
        assertTrue(asked.isEmpty())
    }

    @Test
    fun aBlankFieldIsNotARequest() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onQueryChange("   ")
        vm.search()
        advanceUntilIdle()

        assertEquals(PublicProfileUiState.Idle, vm.state.value)
        assertTrue(asked.isEmpty())
    }

    /**
     * A pseudo typed on a phone readily carries a trailing space, and a space
     * is outside the pseudo's character set: sent as typed, the lookup is a
     * 422 on an account that exists.
     */
    @Test
    fun theTypedPseudoIsTrimmedBeforeBeingSent() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onQueryChange("  Demo ")
        vm.search()
        advanceUntilIdle()

        assertEquals(listOf("Demo"), asked)
        // The case is left alone: the server lowercases on lookup, so `Demo`
        // finds `demo`, and the field keeps what the player typed.
        assertEquals("  Demo ", vm.query.value)
    }

    /** The displayed name comes from the server, not from the field. */
    @Test
    fun theDisplayedPseudoIsTheServersSpellingNotTheTypedOne() = runTest(dispatcher) {
        val vm = viewModel { ApiResult.Success(profile(pseudo = "demo")) }
        vm.onQueryChange("DEMO")
        vm.search()
        advanceUntilIdle()

        assertEquals("demo", (vm.state.value as PublicProfileUiState.Content).pseudo)
    }

    /**
     * Two searches are two different questions. A slow first answer must not
     * land on top of the second and show the wrong player's showcase.
     */
    @Test
    fun aSecondSearchReplacesTheFirstAnswerInFlight() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        var call = 0
        val vm = PublicProfileViewModel(
            loadProfile = { pseudo ->
                asked += pseudo
                if (++call == 1) {
                    gate.await()
                    ApiResult.Success(profile(pseudo = "first"))
                } else {
                    ApiResult.Success(profile(pseudo = "second"))
                }
            },
        )

        vm.onQueryChange("first")
        vm.search()
        advanceUntilIdle()

        vm.onQueryChange("second")
        vm.search()
        advanceUntilIdle()

        // The first call is released only now: its coroutine was cancelled, so
        // nothing of it reaches the state.
        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals("second", (vm.state.value as PublicProfileUiState.Content).pseudo)
        assertEquals(listOf("first", "second"), asked)
    }

    @Test
    fun theFieldKeepsWhatIsTypedWhileALookupIsRunning() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onQueryChange("demo")
        vm.search()
        assertEquals(PublicProfileUiState.Loading, vm.state.value)
        vm.onQueryChange("demo2")
        advanceUntilIdle()

        assertEquals("demo2", vm.query.value)
        assertEquals("demo", (vm.state.value as PublicProfileUiState.Content).pseudo)
    }
}
