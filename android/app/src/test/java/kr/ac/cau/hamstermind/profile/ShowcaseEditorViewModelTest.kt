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
import kr.ac.cau.hamstermind.net.dto.ByRarityDto
import kr.ac.cau.hamstermind.net.dto.CollectionDto
import kr.ac.cau.hamstermind.net.dto.CollectionItemDto
import kr.ac.cau.hamstermind.net.dto.CompletionDto
import kr.ac.cau.hamstermind.net.dto.HamsterDto
import kr.ac.cau.hamstermind.net.dto.MeDto
import kr.ac.cau.hamstermind.net.dto.PublicProfileDto
import kr.ac.cau.hamstermind.net.dto.Rarity
import kr.ac.cau.hamstermind.net.dto.RarityProgressDto
import kr.ac.cau.hamstermind.net.dto.ShowcaseDto
import kr.ac.cau.hamstermind.net.dto.ShowcasePutRequest
import kr.ac.cau.hamstermind.net.dto.ShowcaseSlotDto
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ShowcaseEditorViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    init {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** Every body that reached the API. The ticket's first criterion is its size. */
    private val sent = mutableListOf<ShowcasePutRequest>()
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

    private val ownedCards = listOf(
        card(1), card(2, Rarity.RARE), card(3, Rarity.ULTRA_RARE), card(4, Rarity.LEGENDARY), card(5),
    )

    private fun me(pseudo: String = "leo-dev") = ApiResult.Success(
        MeDto(
            id = "u-1", pseudo = pseudo, email = "leo-dev@example.com",
            packCredit = 10, nextPackInSeconds = 0, showcaseTitle = null,
            completion = CompletionDto(
                5, 280, 1.8,
                ByRarityDto(
                    RarityProgressDto(3, 145), RarityProgressDto(1, 86),
                    RarityProgressDto(1, 39), RarityProgressDto(0, 10),
                ),
            ),
        ),
    )

    private fun profileWith(vararg slots: Pair<Int, HamsterDto>, title: String? = null) =
        ApiResult.Success(
            PublicProfileDto(
                pseudo = "leo-dev",
                createdAt = "2026-11-01T10:00:00Z",
                completionPercent = 1.8,
                showcase = ShowcaseDto(
                    title = title,
                    slots = slots.map { (position, card) -> ShowcaseSlotDto(position, card) },
                    score = computeShowcaseScore(slots.map { it.second }),
                ),
            ),
        )

    private val collection = ApiResult.Success(
        CollectionDto(
            items = ownedCards.map { CollectionItemDto(it, amount = 1, firstObtainedAt = "2026-12-01T10:00:00Z") },
            totalOwned = ownedCards.size,
            totalCards = 280,
        ),
    )

    private fun vm(
        meResult: ApiResult<MeDto> = me(),
        profile: ApiResult<PublicProfileDto> = profileWith(),
        coll: ApiResult<CollectionDto> = collection,
        save: suspend (ShowcasePutRequest) -> ApiResult<ShowcaseDto> = { body ->
            sent += body
            ApiResult.Success(
                ShowcaseDto(
                    title = body.title,
                    slots = body.slots.map { input ->
                        ShowcaseSlotDto(input.position, ownedCards.first { it.id == input.hamsterId })
                    },
                    score = computeShowcaseScore(body.slots.map { i -> ownedCards.first { it.id == i.hamsterId } }),
                ),
            )
        },
    ) = ShowcaseEditorViewModel(
        loadMe = { meResult },
        loadProfile = { pseudo -> profileAskedFor = pseudo; profile },
        loadCollection = { coll },
        saveShowcase = save,
    )

    // ── opening ─────────────────────────────────────────────────────────────

    @Test
    fun theEditorOpensOnTheShowcaseTheServerHas() = runTest(dispatcher) {
        val model = vm(profile = profileWith(1 to card(1), 5 to card(4, Rarity.LEGENDARY), title = "My best"))
        advanceUntilIdle()

        val state = model.state.value
        assertFalse(state.loading)
        assertEquals("My best", state.title)
        assertEquals(setOf(1, 5), state.slots.keys)
        assertEquals(5, state.owned.size)
        assertFalse("nothing has been touched yet", state.dirty)
    }

    /** There is no `GET /me/showcase`: the pseudo from `GET /me` is the only way in. */
    @Test
    fun theShowcaseIsReadThroughThePlayersOwnPseudo() = runTest(dispatcher) {
        vm(meResult = me(pseudo = "someone-else"))
        advanceUntilIdle()

        assertEquals("someone-else", profileAskedFor)
    }

    @Test
    fun aCollectionThatFailsStillLetsTheGridBeEdited() = runTest(dispatcher) {
        val model = vm(coll = ApiResult.NetworkError(ConnectException("down")))
        advanceUntilIdle()

        val state = model.state.value
        assertNull("the editor still opened", state.loadError)
        assertTrue("but the picker has nothing to offer", state.owned.isEmpty())
    }

    @Test
    fun aProfileThatFailsIsAnErrorWithARetry() = runTest(dispatcher) {
        val model = vm(profile = ApiResult.NetworkError(ConnectException("down")))
        advanceUntilIdle()

        assertEquals(EditorLoadError.ServerUnreachable, model.state.value.loadError)
    }

    // ── composing ───────────────────────────────────────────────────────────

    @Test
    fun aCardGoesToThePositionThePickerWasOpenedFor() = runTest(dispatcher) {
        val model = vm()
        advanceUntilIdle()

        model.openPicker(7)
        model.pick(card(2, Rarity.RARE))

        assertEquals("card-2", model.state.value.slots[7]?.id)
        assertNull("the picker closed", model.state.value.picking)
        assertTrue(model.state.value.dirty)
    }

    /**
     * The backend's key is `(user_id, position)`, so nothing there stops the
     * same card appearing twice. The product decision is to move it.
     */
    @Test
    fun pickingACardAlreadyPlacedMovesItInsteadOfCopyingIt() = runTest(dispatcher) {
        val model = vm()
        advanceUntilIdle()

        model.openPicker(1)
        model.pick(card(3, Rarity.ULTRA_RARE))
        model.openPicker(9)
        model.pick(card(3, Rarity.ULTRA_RARE))

        val slots = model.state.value.slots
        assertEquals("only in its new home", mapOf(9 to "card-3"), slots.mapValues { it.value.id })
    }

    @Test
    fun thePickerSaysWhereAPlacedCardCurrentlySits() = runTest(dispatcher) {
        val model = vm()
        advanceUntilIdle()

        model.openPicker(4)
        model.pick(card(1))

        assertEquals(4, model.state.value.positionOf("card-1"))
        assertNull(model.state.value.positionOf("card-5"))
    }

    @Test
    fun pickingForAFilledCellReplacesWhatWasThere() = runTest(dispatcher) {
        val model = vm()
        advanceUntilIdle()

        model.openPicker(2)
        model.pick(card(1))
        model.openPicker(2)
        model.pick(card(5))

        assertEquals(mapOf(2 to "card-5"), model.state.value.slots.mapValues { it.value.id })
    }

    @Test
    fun removingACardEmptiesThatPositionOnly() = runTest(dispatcher) {
        val model = vm(profile = profileWith(3 to card(1), 4 to card(2, Rarity.RARE)))
        advanceUntilIdle()

        model.clear(4)

        assertEquals(setOf(3), model.state.value.slots.keys)
    }

    @Test
    fun theTitleStopsAtTheContractsLimit() = runTest(dispatcher) {
        val model = vm()
        advanceUntilIdle()

        model.setTitle("x".repeat(200))

        assertEquals(SHOWCASE_TITLE_MAX, model.state.value.title.length)
    }

    // ── the projected score ─────────────────────────────────────────────────

    @Test
    fun theProjectedScoreUsesTheSameWeightsAsTheServer() = runTest(dispatcher) {
        val model = vm()
        advanceUntilIdle()

        model.openPicker(1); model.pick(card(1))                        // common     1
        model.openPicker(2); model.pick(card(2, Rarity.RARE))           // rare       3
        model.openPicker(3); model.pick(card(3, Rarity.ULTRA_RARE))     // ultra     10
        model.openPicker(4); model.pick(card(4, Rarity.LEGENDARY))      // legendary 30

        assertEquals(44, model.state.value.projectedScore)
    }

    @Test
    fun anEmptyShowcaseScoresZeroAndSavesAsEmpty() = runTest(dispatcher) {
        val model = vm(profile = profileWith(1 to card(4, Rarity.LEGENDARY)))
        advanceUntilIdle()

        model.clear(1)
        assertEquals(0, model.state.value.projectedScore)

        model.save()
        advanceUntilIdle()

        assertEquals(1, sent.size)
        assertTrue(sent.single().slots.isEmpty())
        assertEquals(0, model.state.value.savedScore)
    }

    // ── saving ──────────────────────────────────────────────────────────────

    @Test
    fun composingTheWholeGridSendsExactlyOneRequest() = runTest(dispatcher) {
        val model = vm()
        advanceUntilIdle()

        (1..SHOWCASE_SLOTS).forEach { position ->
            model.openPicker(position)
            model.pick(ownedCards[(position - 1) % ownedCards.size])
        }
        model.setTitle("My best")
        model.save()
        advanceUntilIdle()

        assertEquals("one PUT for the whole session", 1, sent.size)
        val body = sent.single()
        assertEquals("My best", body.title)
        assertEquals("no position twice", body.slots.size, body.slots.map { it.position }.distinct().size)
        assertEquals("no card twice either", body.slots.size, body.slots.map { it.hamsterId }.distinct().size)
        assertTrue("positions are 1..9", body.slots.all { it.position in 1..SHOWCASE_SLOTS })
    }

    /** The trap the ticket names: sending the index of a compacted list. */
    @Test
    fun theBodyCarriesTheRealPositionsNotListIndices() = runTest(dispatcher) {
        val model = vm()
        advanceUntilIdle()

        model.openPicker(6); model.pick(card(1))
        model.openPicker(9); model.pick(card(2, Rarity.RARE))
        model.save()
        advanceUntilIdle()

        assertEquals(listOf(6, 9), sent.single().slots.map { it.position })
    }

    @Test
    fun removingPositionFourLeavesItOutOfTheBody() = runTest(dispatcher) {
        val model = vm(profile = profileWith(1 to card(1), 4 to card(2, Rarity.RARE), 5 to card(5)))
        advanceUntilIdle()

        model.clear(4)
        model.save()
        advanceUntilIdle()

        assertEquals(listOf(1, 5), sent.single().slots.map { it.position })
    }

    @Test
    fun anEmptyTitleIsSentAsNullNotAsAnEmptyString() = runTest(dispatcher) {
        val model = vm(profile = profileWith(title = "old"))
        advanceUntilIdle()

        model.setTitle("   ")
        model.save()
        advanceUntilIdle()

        assertNull(sent.single().title)
    }

    @Test
    fun aDoubleTapOnSaveSendsOnce() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        val model = vm(save = { body ->
            sent += body
            gate.await()
            ApiResult.Success(ShowcaseDto(body.title, emptyList(), 0))
        })
        advanceUntilIdle()

        model.save()
        model.save()
        advanceUntilIdle()

        assertEquals(1, sent.size)
        gate.complete(Unit)
        advanceUntilIdle()
    }

    @Test
    fun theServersScoreReplacesTheProjectedOne() = runTest(dispatcher) {
        val model = vm()
        advanceUntilIdle()

        model.openPicker(1); model.pick(card(4, Rarity.LEGENDARY))
        assertEquals(30, model.state.value.projectedScore)

        model.save()
        advanceUntilIdle()

        assertEquals(30, model.state.value.savedScore)
        assertFalse("saving is what makes it clean again", model.state.value.dirty)
    }

    // ── failures keep the composition ───────────────────────────────────────

    @Test
    fun aNetworkFailureKeepsEveryCardInPlace() = runTest(dispatcher) {
        val model = vm(save = { ApiResult.NetworkError(ConnectException("airplane mode")) })
        advanceUntilIdle()

        (1..5).forEach { position ->
            model.openPicker(position)
            model.pick(ownedCards[position - 1])
        }
        model.save()
        advanceUntilIdle()

        val state = model.state.value
        assertEquals(SaveError.ServerUnreachable, state.saveError)
        assertEquals("nothing was taken away", 5, state.slots.size)
        assertFalse(state.saving)
    }

    @Test
    fun aRefusedCardIsReportedWithoutClearingTheGrid() = runTest(dispatcher) {
        val model = vm(save = { ApiResult.ApiError(ApiErrorCode.CARD_NOT_OWNED, "nope", 422) })
        advanceUntilIdle()

        model.openPicker(1); model.pick(card(1))
        model.save()
        advanceUntilIdle()

        assertEquals(SaveError.CardNotOwned, model.state.value.saveError)
        assertEquals(1, model.state.value.slots.size)
    }

    @Test
    fun aDuplicatePositionIsItsOwnMessage() = runTest(dispatcher) {
        val model = vm(save = { ApiResult.ApiError(ApiErrorCode.DUPLICATE_POSITION, "nope", 422) })
        advanceUntilIdle()

        model.save()
        advanceUntilIdle()

        assertEquals(SaveError.DuplicatePosition, model.state.value.saveError)
    }

    @Test
    fun retryingAfterAFailureSendsTheSameComposition() = runTest(dispatcher) {
        var fail = true
        val model = vm(save = { body ->
            sent += body
            if (fail) ApiResult.NetworkError(ConnectException("down"))
            else ApiResult.Success(ShowcaseDto(body.title, emptyList(), 0))
        })
        advanceUntilIdle()

        model.openPicker(2); model.pick(card(1))
        model.save()
        advanceUntilIdle()
        assertEquals(SaveError.ServerUnreachable, model.state.value.saveError)

        fail = false
        model.save()
        advanceUntilIdle()

        assertEquals(2, sent.size)
        assertEquals("the same body, untouched", sent[0].slots, sent[1].slots)
        assertNull(model.state.value.saveError)
    }
}
