package kr.ac.cau.hamstermind.profile

import kr.ac.cau.hamstermind.net.dto.HamsterDto

/**
 * The lookup screen's state: one `GET /users/{pseudo}` and its five outcomes.
 *
 * ## Why this is not [ProfileUiState]
 *
 * The two screens show the same showcase, but not the same account data.
 * `GET /users/{pseudo}` carries `completion_percent` and nothing else about
 * the collection — no `owned`, no `total`, no per-rarity breakdown, all of
 * which only `GET /me` has. Reusing [ProfileUiState.Content] here would mean
 * inventing a [kr.ac.cau.hamstermind.net.dto.CompletionDto] with zeroed
 * totals, and a screen that reads "0 / 0" for a player with 47 cards. The
 * grid is what the two screens share, and the grid is shared ([ShowcaseGrid]).
 *
 * ## Why four failures and not one
 *
 * They are four different sentences to a player. "No player has this pseudo"
 * is an answer about the pseudo they typed, and offering Retry on it would
 * invite them to ask the same question again. "Could not reach the server" is
 * not an answer at all, and Retry is the only sensible control. Collapsing
 * them loses the only thing the screen has to say.
 */
sealed interface PublicProfileUiState {

    /** Nothing looked up yet: the field is empty and the player has just arrived. */
    data object Idle : PublicProfileUiState

    data object Loading : PublicProfileUiState

    data class Content(
        /**
         * The server's spelling, not what was typed. Pseudos are stored
         * lowercase and the lookup normalises, so `Leo-Dev` finds `leo-dev`
         * and this is the name to display.
         */
        val pseudo: String,
        /** ISO 8601 from the API, formatted for display by the screen. */
        val createdAt: String,
        /** `completion_percent`, already rounded to one decimal by the server. */
        val completionPercent: Double,
        val showcaseTitle: String?,
        /** Keyed by position 1..9, sparse. Empty when the player has composed nothing. */
        val slots: Map<Int, HamsterDto>,
        /** The server's own score, never recomputed here. */
        val score: Int,
    ) : PublicProfileUiState {
        val hasShowcase: Boolean get() = slots.isNotEmpty()
    }

    /** 404: the pseudo is a usable one, no account holds it. */
    data object NotFound : PublicProfileUiState

    /**
     * 422: the pseudo could never have been registered (too short, too long,
     * or a character outside `[a-zA-Z0-9_-]`). Distinct from [NotFound]
     * because "no player has this pseudo" would be a misleading answer to
     * `leo dev`: the account may well exist, the question was malformed.
     */
    data object InvalidPseudo : PublicProfileUiState

    /** No answer from the server. Retryable, and the only state where retrying is useful. */
    data object Unreachable : PublicProfileUiState

    /** An answer, but not one the contract describes. [httpStatus] is shown, so a report is actionable. */
    data class Failed(val httpStatus: Int) : PublicProfileUiState
}
