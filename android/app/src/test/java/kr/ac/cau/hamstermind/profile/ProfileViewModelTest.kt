package kr.ac.cau.hamstermind.profile

import java.net.ConnectException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kr.ac.cau.hamstermind.net.ApiErrorCode
import kr.ac.cau.hamstermind.net.ApiResult
import kr.ac.cau.hamstermind.net.dto.ByRarityDto
import kr.ac.cau.hamstermind.net.dto.CompletionDto
import kr.ac.cau.hamstermind.net.dto.HamsterDto
import kr.ac.cau.hamstermind.net.dto.MeDto
import kr.ac.cau.hamstermind.net.dto.PublicProfileDto
import kr.ac.cau.hamstermind.net.dto.Rarity
import kr.ac.cau.hamstermind.net.dto.RarityProgressDto
import kr.ac.cau.hamstermind.net.dto.ShowcaseDto
import kr.ac.cau.hamstermind.net.dto.ShowcaseSlotDto
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    init {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private var meCalls = 0
    private var profileCalls = 0
    private var profileAskedFor: String? = null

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

    private fun me(
        pseudo: String = "leo-dev",
        title: String? = "My nine best",
    ) = MeDto(
        id = "u-1", pseudo = pseudo, email = "leo-dev@example.com",
        packCredit = 4, nextPackInSeconds = 300, showcaseTitle = title,
        completion = CompletionDto(
            owned = 47, total = 280, percent = 16.8,
            byRarity = ByRarityDto(
                common = RarityProgressDto(30, 145),
                rare = RarityProgressDto(13, 86),
                ultraRare = RarityProgressDto(3, 39),
                legendary = RarityProgressDto(1, 10),
            ),
        ),
    )

    private fun profile(
        slots: List<ShowcaseSlotDto> = emptyList(),
        score: Int = 0,
        createdAt: String = "2026-11-18T09:12:00.000Z",
    ) = PublicProfileDto(
        pseudo = "leo-dev",
        createdAt = createdAt,
        completionPercent = 16.8,
        showcase = ShowcaseDto(title = "My nine best", slots = slots, score = score),
    )

    private fun viewModel(
        meResult: () -> ApiResult<MeDto> = { ApiResult.Success(me()) },
        profileResult: () -> ApiResult<PublicProfileDto> = { ApiResult.Success(profile()) },
    ) = ProfileViewModel(
        loadMe = { meCalls++; meResult() },
        loadProfile = { pseudo -> profileCalls++; profileAskedFor = pseudo; profileResult() },
    )

    @Test
    fun theProfileStartsLoading() {
        assertEquals(ProfileUiState.Loading, viewModel().state.value)
    }

    @Test
    fun aSuccessfulLoadCarriesIdentityCompletionAndShowcase() = runTest(dispatcher) {
        val vm = viewModel(
            profileResult = {
                ApiResult.Success(
                    profile(
                        slots = listOf(ShowcaseSlotDto(1, card(1)), ShowcaseSlotDto(5, card(2, Rarity.LEGENDARY))),
                        score = 31,
                    ),
                )
            },
        )
        vm.load()
        advanceUntilIdle()

        val content = vm.state.value as ProfileUiState.Content
        assertEquals("leo-dev", content.pseudo)
        assertEquals("2026-11-18T09:12:00.000Z", content.createdAt)
        assertEquals(47, content.completion.owned)
        assertEquals(280, content.completion.total)
        assertEquals("My nine best", content.showcaseTitle)
        assertEquals(31, content.score)
        assertTrue(content.hasShowcase)
    }

    /**
     * The ticket's own pitfall: the API returns a sparse list, and the grid is
     * positional. A card at position 5 must stay at 5.
     */
    @Test
    fun theSlotsAreKeyedByPositionNotByOrder() = runTest(dispatcher) {
        val vm = viewModel(
            profileResult = {
                ApiResult.Success(
                    profile(slots = listOf(ShowcaseSlotDto(5, card(42)), ShowcaseSlotDto(9, card(7)))),
                )
            },
        )
        vm.load()
        advanceUntilIdle()

        val slots = (vm.state.value as ProfileUiState.Content).slots
        assertEquals(setOf(5, 9), slots.keys)
        assertEquals("card-42", slots[5]?.id)
        assertEquals("card-7", slots[9]?.id)
        assertNull(slots[1])
    }

    @Test
    fun anEmptyShowcaseIsContentNotAnError() = runTest(dispatcher) {
        val vm = viewModel(profileResult = { ApiResult.Success(profile(slots = emptyList(), score = 0)) })
        vm.load()
        advanceUntilIdle()

        val content = vm.state.value as ProfileUiState.Content
        assertEquals(emptyMap<Int, HamsterDto>(), content.slots)
        assertEquals(0, content.score)
        assertTrue(!content.hasShowcase)
    }

    /** The second call is keyed by the pseudo the first one returned. */
    @Test
    fun thePublicProfileIsAskedForTheOwnPseudo() = runTest(dispatcher) {
        val vm = viewModel(meResult = { ApiResult.Success(me(pseudo = "someone-else")) })
        vm.load()
        advanceUntilIdle()

        assertEquals("someone-else", profileAskedFor)
    }

    @Test
    fun aFailingMeGivesUnreachableAndNeverCallsThePublicProfile() = runTest(dispatcher) {
        val vm = viewModel(meResult = { ApiResult.NetworkError(ConnectException("refused")) })
        vm.load()
        advanceUntilIdle()

        // No answer at all is not an API error: the screen says "unreachable" (#64).
        assertEquals(ProfileUiState.Unreachable, vm.state.value)
        assertEquals(0, profileCalls)
    }

    @Test
    fun aFailingPublicProfileGivesError() = runTest(dispatcher) {
        val vm = viewModel(
            profileResult = { ApiResult.ApiError(ApiErrorCode.NOT_FOUND, "no such user", 404) },
        )
        vm.load()
        advanceUntilIdle()

        assertEquals(ProfileUiState.Error, vm.state.value)
    }

    @Test
    fun anApiErrorOnMeIsAnErrorNotUnreachable() = runTest(dispatcher) {
        val vm = viewModel(meResult = { ApiResult.ApiError(ApiErrorCode.INTERNAL_ERROR, "boom", 500) })
        vm.load()
        advanceUntilIdle()

        assertEquals(ProfileUiState.Error, vm.state.value)
        assertEquals(0, profileCalls)
    }

    /**
     * The acceptance criterion about returning from the editor: ON_START fires
     * again, and the showcase displayed must be the one that was saved.
     */
    @Test
    fun aSecondLoadPicksUpTheSavedShowcase() = runTest(dispatcher) {
        var slots = listOf(ShowcaseSlotDto(1, card(1)))
        val vm = ProfileViewModel(
            loadMe = { ApiResult.Success(me()) },
            loadProfile = { ApiResult.Success(profile(slots = slots, score = slots.size)) },
        )
        vm.load()
        advanceUntilIdle()
        assertEquals(setOf(1), (vm.state.value as ProfileUiState.Content).slots.keys)

        // the editor saved three cards while the profile was off screen
        slots = listOf(ShowcaseSlotDto(1, card(1)), ShowcaseSlotDto(2, card(2)), ShowcaseSlotDto(7, card(3)))
        vm.load()
        advanceUntilIdle()

        assertEquals(setOf(1, 2, 7), (vm.state.value as ProfileUiState.Content).slots.keys)
    }

    /** A refresh keeps the old content on screen rather than blanking it. */
    @Test
    fun aRefreshDoesNotFallBackToLoading() = runTest(dispatcher) {
        val vm = viewModel()
        vm.load()
        advanceUntilIdle()
        assertTrue(vm.state.value is ProfileUiState.Content)

        vm.load()
        // before the second answer arrives
        assertTrue(vm.state.value is ProfileUiState.Content)
        advanceUntilIdle()
    }

    /**
     * Two ON_STARTs in a row — a rotation during the first fetch — must not
     * fire four requests.
     */
    @Test
    fun aLoadAlreadyInFlightIsNotRestarted() = runTest(dispatcher) {
        val vm = viewModel()
        vm.load()
        vm.load()
        vm.load()
        advanceUntilIdle()

        assertEquals(1, meCalls)
        assertEquals(1, profileCalls)
    }

    @Test
    fun retryAsksAgainAfterAFailure() = runTest(dispatcher) {
        var fail = true
        val vm = ProfileViewModel(
            loadMe = { meCalls++; if (fail) ApiResult.NetworkError(ConnectException("x")) else ApiResult.Success(me()) },
            loadProfile = { ApiResult.Success(profile()) },
        )
        vm.load()
        advanceUntilIdle()
        assertEquals(ProfileUiState.Unreachable, vm.state.value)

        fail = false
        vm.retry()
        advanceUntilIdle()

        assertTrue(vm.state.value is ProfileUiState.Content)
        assertEquals(2, meCalls)
    }

    @Test
    fun aMissingShowcaseTitleIsNullNotAnEmptyString() = runTest(dispatcher) {
        val vm = viewModel(meResult = { ApiResult.Success(me(title = null)) })
        vm.load()
        advanceUntilIdle()

        assertNull((vm.state.value as ProfileUiState.Content).showcaseTitle)
    }
}
