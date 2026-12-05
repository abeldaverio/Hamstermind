package kr.ac.cau.hamstermind.inventory

import kr.ac.cau.hamstermind.net.dto.HamsterDto

/**
 * The card page.
 *
 * [hamster] and [ownership] are loaded by two separate calls and are kept
 * apart on purpose: `GET /hamsters/{id}` says what the card *is*, and
 * `GET /me/collection` says whether this player holds it. A failure of the
 * second must not take the page down — the card is still worth reading, and
 * the only honest thing to do is to say nothing about ownership rather than
 * claim "not owned", which would be a lie about a collection that simply could
 * not be read. So [error] belongs to the card alone, and [ownership] stays
 * null when its own call fails.
 */
data class HamsterDetailUiState(
    val loading: Boolean = true,
    val hamster: HamsterDto? = null,
    /** Null while unknown: not loaded yet, or the collection call failed. */
    val ownership: Ownership? = null,
    val error: DetailError? = null,
)

sealed interface Ownership {
    data object NotOwned : Ownership

    data class Owned(
        /** Copies held, always >= 1. */
        val amount: Int,
        /** ISO 8601 UTC, as the API gives it. Formatted for display at the last moment. */
        val firstObtainedAt: String,
    ) : Ownership
}

sealed interface DetailError {
    /** 404: the id is not a card. Reached through a stale link or a deleted card. */
    data object NotFound : DetailError

    data object ServerUnreachable : DetailError

    data class Unexpected(val httpStatus: Int) : DetailError
}
