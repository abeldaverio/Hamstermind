package kr.ac.cau.hamstermind.profile

import kr.ac.cau.hamstermind.net.dto.CompletionDto
import kr.ac.cau.hamstermind.net.dto.HamsterDto

/**
 * The profile screen's state.
 *
 * ## Why one Error and not a partial screen
 *
 * The screen needs two calls: `GET /me` for the identity and the completion,
 * `GET /users/{pseudo}` for the sign-up date and the showcase. Either one
 * failing gives one retry button rather than a half-drawn profile, because
 * the parts are one picture: a completion percentage above an empty 3x3 grid
 * reads as "you have no showcase", which is a different and wrong statement.
 */
sealed interface ProfileUiState {

    data object Loading : ProfileUiState

    data class Content(
        val pseudo: String,
        /** ISO 8601 from the API, formatted for display by the screen. */
        val createdAt: String,
        val completion: CompletionDto,
        val showcaseTitle: String?,
        /** Keyed by position 1..9, sparse. Empty when nothing is on display. */
        val slots: Map<Int, HamsterDto>,
        /** The server's own score, never recomputed here. */
        val score: Int,
    ) : ProfileUiState {
        val hasShowcase: Boolean get() = slots.isNotEmpty()
    }

    /** The server answered with an error. */
    data object Error : ProfileUiState

    /**
     * No answer at all (no network, server stopped, timeout): told apart from
     * [Error] so the screen can say which side to look at (#64).
     */
    data object Unreachable : ProfileUiState
}
