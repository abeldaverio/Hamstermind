package kr.ac.cau.hamstermind.profile

import kr.ac.cau.hamstermind.net.dto.HamsterDto
import kr.ac.cau.hamstermind.net.dto.Rarity

/** Why the editor could not be opened at all. */
sealed interface EditorLoadError {
    data object ServerUnreachable : EditorLoadError
    data class Unexpected(val httpStatus: Int) : EditorLoadError
}

/**
 * Why a save was refused.
 *
 * Each of these keeps the composition on screen. A player who has just placed
 * nine cards and lost the network must not be handed an empty grid; that is
 * the one failure the ticket calls out by name.
 */
sealed interface SaveError {
    data object ServerUnreachable : SaveError

    /** 422. Unreachable through the UI — the picker only offers owned cards — but the API can still say it. */
    data object CardNotOwned : SaveError

    /** 422. Likewise unreachable: positions are map keys, so one position cannot appear twice. */
    data object DuplicatePosition : SaveError

    data class Unexpected(val httpStatus: Int) : SaveError
}

/** The picker's own filters. Search is by name; rarity narrows the same way the inventory does. */
data class PickerFilters(
    val query: String = "",
    val rarity: Rarity? = null,
)

/**
 * Everything the editor holds, and it holds **everything**: nothing reaches
 * the server until Save.
 *
 * `PUT /me/showcase` is a full replacement, so saving per tap would mean nine
 * replacements for one editing session, and a showcase frozen half-composed
 * if the fifth of them failed.
 *
 * [slots] is keyed by **position**, 1..9. The ticket names the alternative as
 * a trap: serialising the index of a compacted list sends every card back to
 * the top-left of the grid.
 */
data class ShowcaseEditorUiState(
    val loading: Boolean = true,
    val title: String = "",
    val slots: Map<Int, HamsterDto> = emptyMap(),
    /** Every card the player owns, in the order the API returned them. The picker's whole source. */
    val owned: List<HamsterDto> = emptyList(),
    /** The position the picker is choosing for, or null when it is closed. */
    val picking: Int? = null,
    val pickerFilters: PickerFilters = PickerFilters(),
    val saving: Boolean = false,
    val loadError: EditorLoadError? = null,
    val saveError: SaveError? = null,
    /** The score the server answered with on the last successful save. Null until then. */
    val savedScore: Int? = null,
    /** What was loaded, to tell a composed showcase from an untouched one. */
    val baselineTitle: String = "",
    val baselineSlots: Map<Int, HamsterDto> = emptyMap(),
) {
    /** What the save would score, computed with the mirrored weights. */
    val projectedScore: Int get() = computeShowcaseScore(slots.values)

    val filled: Int get() = slots.size

    /** Leaving now would lose something. Drives the confirmation on Back. */
    val dirty: Boolean
        get() = title != baselineTitle || slots.mapValues { it.value.id } != baselineSlots.mapValues { it.value.id }

    /** Where a card already sits, if it does. Lets the picker say so before it is tapped. */
    fun positionOf(hamsterId: String): Int? =
        slots.entries.firstOrNull { it.value.id == hamsterId }?.key

    /** The owned cards the picker should list, after search and rarity. */
    val pickable: List<HamsterDto>
        get() {
            val query = pickerFilters.query.trim()
            return owned.filter { card ->
                (pickerFilters.rarity == null || card.rarity == pickerFilters.rarity) &&
                    (query.isEmpty() || card.name.contains(query, ignoreCase = true))
            }
        }
}
