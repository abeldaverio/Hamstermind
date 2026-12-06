package kr.ac.cau.hamstermind.booster

import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kr.ac.cau.hamstermind.net.ApiErrorCode
import kr.ac.cau.hamstermind.net.ApiResult
import kr.ac.cau.hamstermind.net.dto.ByRarityDto
import kr.ac.cau.hamstermind.net.dto.CompletionDto
import kr.ac.cau.hamstermind.net.dto.HamsterDto
import kr.ac.cau.hamstermind.net.dto.MeDto
import kr.ac.cau.hamstermind.net.dto.PackCardDto
import kr.ac.cau.hamstermind.net.dto.PackOpeningDto
import kr.ac.cau.hamstermind.net.dto.Rarity
import kr.ac.cau.hamstermind.net.dto.RarityProgressDto
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * In virtual time: [clock] and every `delay` read the test scheduler, so two
 * minutes pass instantly and exactly.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BoosterViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    init {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val now: Long get() = dispatcher.scheduler.currentTime

    /**
     * Answers like the real server: the countdown is computed from ITS clock
     * (the same virtual time here), so a refresh after 2 minutes says 2
     * minutes less, and a credit appears when the server decides it does.
     */
    private inner class FakeServer(var credit: Int, nextInSeconds: Int) {
        var nextAt: Long = now + nextInSeconds * 1000L
        var meCalls = 0
        var openCalls = 0
        var meGate: CompletableDeferred<Unit>? = null
        var openAnswer: ApiResult<PackOpeningDto>? = null

        fun nextIn(): Int = if (credit >= PACK_CREDIT_CAP) 0 else ((nextAt - now + 999) / 1000).toInt().coerceAtLeast(0)

        suspend fun me(): ApiResult<MeDto> {
            meCalls++
            meGate?.await()
            val p = RarityProgressDto(0, 0)
            return ApiResult.Success(
                MeDto("id", "g", "a@b.com", credit, nextIn(), null, CompletionDto(0, 280, 0.0, ByRarityDto(p, p, p, p))),
            )
        }

        suspend fun open(): ApiResult<PackOpeningDto> {
            openCalls++
            openAnswer?.let { return it }
            credit--
            val h = HamsterDto("id", "Hamster", "d", "@almarts27", "u", "s", Rarity.RARE, null, emptyList())
            return ApiResult.Success(
                PackOpeningDto("p", "2026-12-02T00:00:00Z", List(5) { PackCardDto(h, it % 2 == 0) }, credit, nextIn()),
            )
        }
    }

    private fun vm(server: FakeServer) = BoosterViewModel(server::me, server::open, clock = { now })

    /** Starts the screen and lets the first GET /me land. */
    private fun TestScope.started(server: FakeServer): BoosterViewModel =
        vm(server).also { it.onStart(); runCurrent() }

    private fun TestScope.stop(vm: BoosterViewModel) {
        vm.onStop()
        runCurrent()
    }

    @Test
    fun `3 credits show a countdown that follows the server value`() = runTest(dispatcher) {
        val vm = started(FakeServer(credit = 3, nextInSeconds = 412))
        with(vm.state.value) {
            assertEquals(Stock.AVAILABLE, stock)
            assertEquals(3, credit)
            assertEquals(412L, secondsLeft)
        }
        advanceTimeBy(120_000); runCurrent()
        assertEquals(292L, vm.state.value.secondsLeft)
        stop(vm)
    }

    @Test
    fun `a stock at the cap is full, with no countdown and no polling`() = runTest(dispatcher) {
        val server = FakeServer(credit = PACK_CREDIT_CAP, nextInSeconds = 0)
        val vm = started(server)
        assertEquals(Stock.FULL, vm.state.value.stock)
        assertNull(vm.state.value.secondsLeft)

        advanceTimeBy(60_000); runCurrent()
        assertEquals(1, server.meCalls)
        stop(vm)
    }

    @Test
    fun `0 credits is empty and cannot open`() = runTest(dispatcher) {
        val server = FakeServer(credit = 0, nextInSeconds = 95)
        val vm = started(server)
        assertEquals(Stock.EMPTY, vm.state.value.stock)
        assertFalse(vm.state.value.canOpen)

        vm.openPack(); runCurrent()
        assertEquals(0, server.openCalls)
        stop(vm)
    }

    @Test
    fun `at 0 the credit changes only once the server says so`() = runTest(dispatcher) {
        val server = FakeServer(credit = 3, nextInSeconds = 5)
        val vm = started(server)

        // The server accrues at its own deadline; the next one is 10 min on.
        server.credit = 4
        server.nextAt = server.nextAt + 600_000
        server.meGate = CompletableDeferred()

        advanceTimeBy(5_000); runCurrent()
        with(vm.state.value) {
            assertTrue(awaitingServer)
            assertEquals("not incremented locally", 3, credit)
        }
        assertEquals(2, server.meCalls)

        server.meGate!!.complete(Unit); runCurrent()
        with(vm.state.value) {
            assertEquals(4, credit)
            assertFalse(awaitingServer)
            assertEquals(600L, secondsLeft)
        }
        stop(vm)
    }

    @Test
    fun `two minutes of sleep are counted, even before the refresh lands`() = runTest(dispatcher) {
        val server = FakeServer(credit = 3, nextInSeconds = 412)
        val vm = started(server)
        stop(vm)

        advanceTimeBy(120_000) // screen off: no ticks at all
        server.meGate = CompletableDeferred()
        vm.onStart(); runCurrent()
        assertEquals(292L, vm.state.value.secondsLeft)

        server.meGate!!.complete(Unit); runCurrent()
        assertEquals(292L, vm.state.value.secondsLeft)
        stop(vm)
    }

    @Test
    fun `a rotation does not reset the countdown`() = runTest(dispatcher) {
        val vm = started(FakeServer(credit = 3, nextInSeconds = 412))
        advanceTimeBy(30_000); runCurrent()

        // A rotation is ON_STOP then ON_START on the same ViewModel.
        stop(vm)
        vm.onStart(); runCurrent()
        assertEquals(382L, vm.state.value.secondsLeft)
        stop(vm)
    }

    @Test
    fun `the countdown never reads the wall clock`() {
        // By construction: the only time source is the injected clock,
        // SystemClock.elapsedRealtime() in the app. This test pins that no
        // other time source sneaks into the ViewModel.
        val source = java.io.File("src/main/java/kr/ac/cau/hamstermind/booster/BoosterViewModel.kt").readText()
        val code = source.lines().filterNot { it.trimStart().startsWith("*") || it.trimStart().startsWith("//") }
        assertFalse(code.any { "currentTimeMillis" in it || "Instant.now" in it || "LocalDateTime" in it })
    }

    @Test
    fun `opening uses the response's credit and countdown, with no extra GET me`() = runTest(dispatcher) {
        val server = FakeServer(credit = 3, nextInSeconds = 412)
        val vm = started(server)
        vm.openPack(); runCurrent()

        with(vm.state.value) {
            assertEquals(5, opened!!.cards.size)
            assertEquals(2, credit)
            assertEquals(412L, secondsLeft)
            assertFalse(opening)
        }
        assertEquals(1, server.meCalls)

        vm.dismissOpened()
        assertNull(vm.state.value.opened)
        stop(vm)
    }

    @Test
    fun `a double tap opens one pack`() = runTest(dispatcher) {
        val server = FakeServer(credit = 3, nextInSeconds = 412)
        val vm = started(server)
        vm.openPack(); vm.openPack(); vm.openPack()
        runCurrent()
        assertEquals(1, server.openCalls)
        stop(vm)
    }

    @Test
    fun `409 NO_PACK_AVAILABLE shows a message and resynchronises`() = runTest(dispatcher) {
        val server = FakeServer(credit = 1, nextInSeconds = 412)
        val vm = started(server)
        server.credit = 0 // spent elsewhere: our "1" is stale
        server.openAnswer = ApiResult.ApiError(ApiErrorCode.NO_PACK_AVAILABLE, "x", 409)

        vm.openPack(); runCurrent()

        assertEquals(BoosterError.NoPackAvailable, vm.state.value.error)
        assertEquals(2, server.meCalls)
        assertEquals(Stock.EMPTY, vm.state.value.stock)
        stop(vm)
    }

    @Test
    fun `no network before the tap is a plain network error, nothing spent`() = runTest(dispatcher) {
        val server = FakeServer(credit = 3, nextInSeconds = 412)
        server.openAnswer = ApiResult.NetworkError(ConnectException("Network is unreachable"))
        val vm = started(server)

        vm.openPack(); runCurrent()

        with(vm.state.value) {
            assertEquals(BoosterError.ServerUnreachable, error)
            assertEquals("no credit decremented in the display", 3, credit)
            assertFalse(opening)
        }
        stop(vm)
    }

    @Test
    fun `a lost response is maybe-opened, never retried, never stuck`() = runTest(dispatcher) {
        val server = FakeServer(credit = 3, nextInSeconds = 412)
        server.openAnswer = ApiResult.NetworkError(SocketTimeoutException("timeout"))
        val vm = started(server)

        vm.openPack(); runCurrent()
        advanceTimeBy(60_000); runCurrent()

        with(vm.state.value) {
            assertEquals(BoosterError.MaybeOpened, error)
            assertFalse("not stuck on a spinner", opening)
            assertEquals("the server alone can say what is left", 3, credit)
        }
        assertEquals(1, server.openCalls)
        stop(vm)
    }

    @Test
    fun `refresh after a lost response shows the server's credit and clears the warning`() = runTest(dispatcher) {
        val server = FakeServer(credit = 3, nextInSeconds = 412)
        server.openAnswer = ApiResult.NetworkError(IOException("unexpected end of stream"))
        val vm = started(server)
        vm.openPack(); runCurrent()
        assertEquals(BoosterError.MaybeOpened, vm.state.value.error)

        server.credit = 2 // it had gone through
        vm.refresh(); runCurrent()

        assertNull(vm.state.value.error)
        assertEquals(2, vm.state.value.credit)
        assertEquals("Refresh never re-sends the opening", 1, server.openCalls)
        stop(vm)
    }

    @Test
    fun `which failures certainly never reached the server`() {
        assertTrue(ConnectException().requestNeverLeft())
        assertTrue(UnknownHostException().requestNeverLeft())
        assertTrue(NoRouteToHostException().requestNeverLeft())
        assertFalse(SocketTimeoutException().requestNeverLeft())
        assertFalse(IOException("unexpected end of stream").requestNeverLeft())
        assertFalse(java.net.SocketException("Connection reset").requestNeverLeft())
    }

    @Test
    fun `a server stuck at 0 is asked at most every 5 seconds`() = runTest(dispatcher) {
        val server = FakeServer(credit = 3, nextInSeconds = 0)
        server.nextAt = Long.MIN_VALUE / 2 // always "due", never accrues
        val vm = started(server)

        advanceTimeBy(30_000); runCurrent()
        assertTrue("${server.meCalls} calls in 30 s", server.meCalls <= 1 + 6)
        stop(vm)
    }

    // --- reveal (#39) ------------------------------------------------------

    @Test
    fun `a new pack starts face down, then turns over one card per step, in API order`() = runTest(dispatcher) {
        val vm = started(FakeServer(credit = 3, nextInSeconds = 412))
        vm.openPack(); runCurrent()
        assertEquals(0, vm.state.value.revealed)
        assertFalse(vm.state.value.showSummary)

        repeat(5) { i ->
            vm.revealNext()
            assertEquals(i + 1, vm.state.value.revealed)
        }
        assertFalse("the 5th card is still on screen", vm.state.value.showSummary)
        vm.revealNext()
        assertTrue(vm.state.value.showSummary)
        vm.revealNext()
        assertEquals(5, vm.state.value.revealed)
        stop(vm)
    }

    @Test
    fun `skip reaches the summary from any step, before the first card included`() = runTest(dispatcher) {
        val server = FakeServer(credit = 5, nextInSeconds = 412)
        val vm = started(server)
        for (step in 0..5) {
            vm.openPack(); runCurrent()
            repeat(step) { vm.revealNext() }
            vm.skipToSummary()
            with(vm.state.value) {
                assertTrue("step $step", showSummary)
                assertEquals(5, revealed)
            }
            vm.dismissOpened()
            if (vm.state.value.credit == 0) break
        }
        stop(vm)
    }

    @Test
    fun `closing the summary goes back to the stock with no network call`() = runTest(dispatcher) {
        val server = FakeServer(credit = 3, nextInSeconds = 412)
        val vm = started(server)
        vm.openPack(); runCurrent()
        vm.skipToSummary()
        val calls = server.meCalls

        vm.dismissOpened(); runCurrent()
        with(vm.state.value) {
            assertNull(opened)
            assertEquals(0, revealed)
            assertFalse(showSummary)
            assertEquals(2, credit)
        }
        assertEquals(calls, server.meCalls)
        stop(vm)
    }

    @Test
    fun `reveal steps without a pack do nothing`() = runTest(dispatcher) {
        val vm = started(FakeServer(credit = 3, nextInSeconds = 412))
        vm.revealNext(); vm.skipToSummary()
        assertEquals(0, vm.state.value.revealed)
        assertFalse(vm.state.value.showSummary)
        stop(vm)
    }

    @Test
    fun `countdown format`() {
        assertEquals("6:52", formatCountdown(412))
        assertEquals("0:05", formatCountdown(5))
        assertEquals("10:00", formatCountdown(600))
        assertEquals("1:06:40", formatCountdown(4000))
    }

    @Test
    fun `the reveal goes from the most common card to the rarest, keeping the draw order within a rarity`() {
        fun card(id: String, rarity: Rarity) = PackCardDto(
            HamsterDto(id, id, "", "@almarts27", "", "", rarity, null, emptyList()),
            wasNew = false,
        )
        val drawn = PackOpeningDto(
            packOpeningId = "p",
            openedAt = "2026-12-06T00:00:00Z",
            cards = listOf(
                card("legendary", Rarity.LEGENDARY),
                card("common-a", Rarity.COMMON),
                card("ultra", Rarity.ULTRA_RARE),
                card("rare", Rarity.RARE),
                card("common-b", Rarity.COMMON),
            ),
            packCreditLeft = 0,
            nextPackInSeconds = 0,
        )

        assertEquals(
            listOf("common-a", "common-b", "rare", "ultra", "legendary"),
            drawn.inRevealOrder().cards.map { it.hamster.id },
        )
    }
}
