package kr.ac.cau.hamstermind.inventory

import kr.ac.cau.hamstermind.net.dto.CollectionItemDto
import kr.ac.cau.hamstermind.net.dto.HamsterDto

/**
 * What `GET /hamsters` is asked for at a time. The server's own default is 50
 * and it caps the parameter at 100 (`api/src/routes/index.ts`), so this is the
 * default spelled out rather than a value to tune: 280 cards come down in 6
 * pages.
 */
const val CATALOGUE_PAGE_SIZE = 50

enum class InventoryTab { COLLECTION, CATALOGUE }

/**
 * Why a data class per pane and not one sealed `Loading | Content | Empty |
 * Error` state, which is what the ticket sketches: a failure while loading
 * page 4 must not throw away pages 1 to 3. The ticket says as much further
 * down — *"a Retry button that does not lose the pages already loaded"* — and
 * the two cannot both hold if the error is a state that replaces the content.
 * So the error sits **beside** the items, and the screen reads the four cases
 * off the derived properties below. `BoosterUiState` made the same call for
 * the same reason.
 */
sealed interface InventoryError {
    /** No answer at all: nothing to say about the API, so never show its words. */
    data object ServerUnreachable : InventoryError

    /**
     * The server answered with an error. A 401 lands here too and that is
     * fine: `UnauthorizedInterceptor` has already ended the session and the
     * nav host is on its way to Login, so this screen only has to not crash.
     * See `net/README.md`, "When the session dies: you do nothing".
     */
    data class Unexpected(val httpStatus: Int) : InventoryError
}

/** The Catalogue tab: all 280 cards, paginated. */
data class CataloguePane(
    val items: List<HamsterDto> = emptyList(),
    /** Highest page that came back successfully. 0 = nothing loaded yet. */
    val pagesLoaded: Int = 0,
    /** The server's count of matching cards. Null until the first answer. */
    val total: Int? = null,
    /** First page only. Later pages use [loadingMore] and keep the grid up. */
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    /**
     * The server has nothing left to give: the last page came back shorter
     * than [CATALOGUE_PAGE_SIZE], or added no card that was not already held.
     *
     * This is needed *on top of* comparing against [total]. Pages are
     * de-duplicated by id, so a page whose cards were all already in the list
     * adds nothing, `items.size` stays under `total` for good, and the grid
     * would ask for that same page every time it was scrolled to. The flag is
     * what stops it.
     */
    val exhausted: Boolean = false,
    val error: InventoryError? = null,
) {
    val endReached: Boolean get() = exhausted || (total != null && items.size >= total)

    /** Answered, and there is genuinely nothing: not "not loaded yet". */
    val isEmpty: Boolean get() = total != null && items.isEmpty()

    /**
     * `error == null` is deliberate: after a page fails, scrolling must not
     * keep firing requests at a server that just refused one. The Retry
     * button clears the error, which is what re-arms pagination.
     */
    val canLoadMore: Boolean
        get() = !loading && !loadingMore && error == null && total != null && !endReached
}

/** The My collection tab: `GET /me/collection` returns the lot in one answer. */
data class CollectionPane(
    val items: List<CollectionItemDto> = emptyList(),
    val totalOwned: Int = 0,
    val totalCards: Int = 0,
    /** At least one answer has come back. Tells "empty collection" from "not asked yet". */
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val error: InventoryError? = null,
) {
    val isEmpty: Boolean get() = loaded && items.isEmpty()
}

data class InventoryUiState(
    val tab: InventoryTab = InventoryTab.COLLECTION,
    val collection: CollectionPane = CollectionPane(),
    val catalogue: CataloguePane = CataloguePane(),
)
