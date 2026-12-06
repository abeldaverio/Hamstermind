package kr.ac.cau.hamstermind.booster

import kr.ac.cau.hamstermind.net.dto.PackOpeningDto

/**
 * The server's cap on stored credits (api/src/packs/accrual.ts, PACK_CREDIT_CAP).
 * A copy for display only ("Stock full (5)", no countdown when full): the
 * server enforces it. Change both together.
 */
const val PACK_CREDIT_CAP = 5

/**
 * The booster screen. A data class rather than one sealed state per case: the
 * credit stays on screen while a pack opens, and an error shows on top of
 * whatever was there. The four cases the player sees are derived in [stock].
 */
data class BoosterUiState(
    /** Only the very first load: later refreshes keep the current values on screen. */
    val loading: Boolean = true,
    /**
     * From GET /me, re-read on every return to the screen: a pseudo changed in
     * Settings shows here without a relaunch. Null until the first answer.
     */
    val pseudo: String? = null,
    val credit: Int = 0,
    /**
     * Seconds until the next credit, recomputed every tick from the server's
     * value; null when the stock is full (nothing to count down to).
     */
    val secondsLeft: Long? = null,
    /** The countdown hit 0 and GET /me is being re-asked. The credit has NOT been incremented locally. */
    val awaitingServer: Boolean = false,
    val opening: Boolean = false,
    /** The pack just opened, shown until dismissed. */
    val opened: PackOpeningDto? = null,
    /**
     * How many of [opened]'s cards are face up, 0 to 5. In the ViewModel, not
     * in the composition: a rotation must neither replay the reveal (the
     * player would think they got a second pack) nor hide cards already seen.
     */
    val revealed: Int = 0,
    /** The 5-card summary is showing (the reveal ended or was skipped). */
    val showSummary: Boolean = false,
    val error: BoosterError? = null,
) {
    val stock: Stock
        get() = when {
            loading -> Stock.LOADING
            credit >= PACK_CREDIT_CAP -> Stock.FULL
            credit > 0 -> Stock.AVAILABLE
            else -> Stock.EMPTY
        }

    val canOpen: Boolean get() = !loading && !opening && credit > 0
}

enum class Stock { LOADING, AVAILABLE, FULL, EMPTY }

sealed interface BoosterError {
    /**
     * No answer, and the request never left the phone (no network, server
     * down): nothing was spent.
     */
    data object ServerUnreachable : BoosterError

    /**
     * An opening was sent but its answer never came back. The server may have
     * spent the credit and recorded the cards. NOT retried, ever: see the
     * Android README, "A pack opening whose response is lost".
     */
    data object MaybeOpened : BoosterError

    /** 409 NO_PACK_AVAILABLE: the normal state between two credits; the screen reloads. */
    data object NoPackAvailable : BoosterError

    data class Unexpected(val httpStatus: Int) : BoosterError
}
