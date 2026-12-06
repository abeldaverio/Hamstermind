package kr.ac.cau.hamstermind.booster

import android.os.SystemClock
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kr.ac.cau.hamstermind.HamstermindApp
import kr.ac.cau.hamstermind.net.ApiErrorCode
import kr.ac.cau.hamstermind.net.ApiResult
import kr.ac.cau.hamstermind.net.dto.MeDto
import kr.ac.cau.hamstermind.net.dto.PackOpeningDto

/**
 * The booster screen's state, and its countdown.
 *
 * ## The countdown
 *
 * The server is the only source of truth. Each answer (GET /me, or an
 * opening) gives `next_pack_in_seconds`; it is turned into a DEADLINE on
 * [clock], `SystemClock.elapsedRealtime()`:
 *
 *     deadline = elapsedRealtime() + next_pack_in_seconds * 1000
 *
 * and each tick only displays `deadline - elapsedRealtime()`. Nothing is
 * counted by adding up ticks, so:
 * - a late or skipped tick changes nothing: the next one shows the right value;
 * - sleep is counted: elapsedRealtime keeps running while the phone sleeps;
 * - the phone's clock is never read: changing the time or the timezone, or a
 *   network time resync, cannot move the countdown (currentTimeMillis would).
 *
 * At 0 the credit is NOT incremented here: the cap and the accrual are
 * server rules. The screen asks GET /me again and shows what it answers.
 *
 * The tick lives in [viewModelScope], started by [onStart] and stopped by
 * [onStop], so it survives recompositions and rotations and does not run
 * while the app is in the background.
 */
/**
 * Whether a failed call certainly never reached the server: the connection
 * itself could not be made (no network, airplane mode, nothing listening,
 * unknown host). Anything else — a timeout, a connection reset, a response cut
 * off — may have happened after the server acted on the request.
 */
internal fun IOException.requestNeverLeft(): Boolean =
    this is ConnectException || this is UnknownHostException || this is NoRouteToHostException

/**
 * The pack, its cards sorted from the most common to the rarest, so the reveal
 * builds up to its best card instead of spending it first.
 *
 * Stable: two cards of the same rarity keep the server's order (it is the
 * order they were drawn in). Sorted here, once, when the opening arrives,
 * rather than in the screen: the reveal and the summary then show the same
 * order, and `revealed` (an index into the list) means the same thing to both.
 *
 * `ordinal` is the rank because [Rarity] is declared common-first; that is
 * the client enum, not the Postgres one, which is declared legendary-first.
 */
internal fun PackOpeningDto.inRevealOrder(): PackOpeningDto =
    copy(cards = cards.sortedBy { it.hamster.rarity.ordinal })

class BoosterViewModel(
    private val loadMe: suspend () -> ApiResult<MeDto>,
    private val openPackCall: suspend () -> ApiResult<PackOpeningDto>,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
) : ViewModel() {

    private val _state = MutableStateFlow(BoosterUiState())
    val state: StateFlow<BoosterUiState> = _state.asStateFlow()

    /** Deadline of the next credit, on [clock]. Null when full. */
    private var deadline: Long? = null
    private var ticker: Job? = null
    private var refreshing: Job? = null
    /** When the countdown last triggered a GET /me, on [clock]. */
    private var lastAutoRefresh: Long? = null

    /** The screen is visible: refresh from the server and start ticking. */
    fun onStart() {
        // Coming back to the foreground is exactly when the local state may
        // be stale (another device opened a pack, the server was reset...).
        refresh()
        if (ticker?.isActive != true) ticker = viewModelScope.launch { tick() }
    }

    /** The screen is hidden: no ticking, no network, in the background. */
    fun onStop() {
        ticker?.cancel()
        ticker = null
    }

    fun refresh() {
        if (refreshing?.isActive == true) return
        refreshing = viewModelScope.launch {
            when (val result = loadMe()) {
                is ApiResult.Success -> {
                    _state.update { it.copy(pseudo = result.data.pseudo) }
                    applyServer(result.data.packCredit, result.data.nextPackInSeconds)
                }
                is ApiResult.NetworkError -> _state.update {
                    it.copy(loading = false, awaitingServer = false, error = BoosterError.ServerUnreachable)
                }
                // A 401 is handled by the session (net/UnauthorizedInterceptor),
                // which navigates away; anything else is shown.
                is ApiResult.ApiError -> _state.update {
                    it.copy(loading = false, awaitingServer = false, error = BoosterError.Unexpected(result.httpStatus))
                }
            }
        }
    }

    fun openPack() {
        val current = _state.value
        // The disabled button is the first barrier; this is the real one on
        // the client. The server's row lock (5.3) is the real one overall.
        if (!current.canOpen) return
        _state.update { it.copy(opening = true, error = null) }

        viewModelScope.launch {
            when (val result = openPackCall()) {
                is ApiResult.Success -> {
                    // The response carries the new credit and countdown: no
                    // extra GET /me needed.
                    applyServer(result.data.packCreditLeft, result.data.nextPackInSeconds)
                    // The cards are already recorded on the server at this
                    // point; the reveal that follows is purely cosmetic and
                    // nothing waits for it to finish.
                    _state.update {
                        it.copy(opening = false, opened = result.data.inRevealOrder(), revealed = 0, showSummary = false)
                    }
                }
                is ApiResult.ApiError -> {
                    _state.update {
                        it.copy(
                            opening = false,
                            error = if (result.code == ApiErrorCode.NO_PACK_AVAILABLE) {
                                BoosterError.NoPackAvailable
                            } else {
                                BoosterError.Unexpected(result.httpStatus)
                            },
                        )
                    }
                    // A 409 almost always means the shown credit was stale.
                    if (result.code == ApiErrorCode.NO_PACK_AVAILABLE) refresh()
                }
                // NEVER retried, automatically or otherwise: the opening spends
                // a credit, and if the request reached the server the credit
                // is gone and the cards are recorded. A retry would spend a
                // second credit for a pack the player believes is the first.
                // Whether it can have reached the server decides the message;
                // the credit shown is left alone either way, only the server
                // can say what it is now (the Refresh button asks it).
                is ApiResult.NetworkError -> _state.update {
                    it.copy(
                        opening = false,
                        error = if (result.cause.requestNeverLeft()) {
                            BoosterError.ServerUnreachable
                        } else {
                            BoosterError.MaybeOpened
                        },
                    )
                }
            }
        }
    }

    /** Turns the next card over; after the last one, shows the summary. */
    fun revealNext() = _state.update {
        val cards = it.opened?.cards ?: return@update it
        when {
            it.showSummary -> it
            it.revealed < cards.size -> it.copy(revealed = it.revealed + 1)
            else -> it.copy(showSummary = true)
        }
    }

    /** Skip: straight to the summary, from any step, the first one included. */
    fun skipToSummary() = _state.update {
        val cards = it.opened?.cards ?: return@update it
        it.copy(revealed = cards.size, showSummary = true)
    }

    /**
     * The summary has been looked at: back to the stock. No network call: the
     * credit and the countdown already come from the opening's response.
     */
    fun dismissOpened() = _state.update { it.copy(opened = null, revealed = 0, showSummary = false) }

    fun dismissError() = _state.update { it.copy(error = null) }

    private fun applyServer(credit: Int, nextPackInSeconds: Int) {
        // next_pack_in_seconds is 0 when the cap is reached: nothing to count.
        deadline = if (credit >= PACK_CREDIT_CAP) null else clock() + nextPackInSeconds * 1000L
        _state.update {
            it.copy(
                loading = false,
                credit = credit,
                secondsLeft = secondsLeft(),
                awaitingServer = false,
                // The server answered: a connectivity message is now stale,
                // and so is "maybe opened", since the credit shown is the
                // server's own.
                error = when (it.error) {
                    BoosterError.ServerUnreachable, BoosterError.MaybeOpened -> null
                    else -> it.error
                },
            )
        }
    }

    /** Rounded up, like the server: "1 s left" until the last millisecond. */
    private fun secondsLeft(): Long? = deadline?.let { d -> ((d - clock()).coerceAtLeast(0) + 999) / 1000 }

    private suspend fun kotlinx.coroutines.CoroutineScope.tick() {
        while (isActive) {
            val left = secondsLeft()
            _state.update { it.copy(secondsLeft = left) }

            val now = clock()
            val throttled = lastAutoRefresh?.let { now - it < AUTO_REFRESH_MIN_MS } ?: false
            if (left == 0L && !_state.value.awaitingServer && !_state.value.loading && !throttled) {
                // Ask the server instead of adding 1 to the credit. Throttled:
                // should the server ever answer 0 again (clock skew between
                // its accrual and our deadline), this must not become one
                // GET /me per second.
                lastAutoRefresh = now
                _state.update { it.copy(awaitingServer = true) }
                refresh()
            }

            // Wake on the next whole second of the countdown rather than every
            // 1000 ms from now, so the display never lags a tick behind.
            val d = deadline
            val wait = if (d == null) 1000L else ((d - clock()) % 1000).let { if (it <= 0) 1000L else it }
            delay(wait)
        }
    }

    companion object {
        private const val AUTO_REFRESH_MIN_MS = 5_000L

        val Factory = viewModelFactory {
            initializer {
                val api = (this[APPLICATION_KEY] as HamstermindApp).api
                BoosterViewModel(loadMe = api::getMe, openPackCall = api::openPack)
            }
        }
    }
}
