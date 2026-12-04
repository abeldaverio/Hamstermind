package kr.ac.cau.hamstermind.inventory

import kr.ac.cau.hamstermind.net.dto.CollectionItemDto
import kr.ac.cau.hamstermind.net.dto.CompletionDto
import kr.ac.cau.hamstermind.net.dto.CollectionSort
import kr.ac.cau.hamstermind.net.dto.HamsterDto
import kr.ac.cau.hamstermind.net.dto.Rarity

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

/**
 * The filter bar (#48). One rarity at a time, and one sort order.
 *
 * ## Why [sort] reaches only the collection
 *
 * `GET /me/collection` takes `sort=name|rarity|obtained`. `GET /hamsters`
 * takes **no sort parameter at all** in the frozen contract — and it does not
 * reject one either: `?sort=rarity` there answers `200` with the cards in
 * their usual `name, id` order, because zod strips the unknown key. A sort
 * selector on the Catalogue tab would therefore look like it worked and
 * quietly do nothing, which is worse than not offering it. So the selector is
 * shown on My collection only, and the catalogue keeps the server's order.
 * Adding `sort` to `GET /hamsters` is a change to a contract all three of us
 * code against, so it belongs in its own ticket, not in this one.
 *
 * The rarity filter has no such problem: both endpoints take `rarity`.
 */
data class InventoryFilters(
    val rarity: Rarity? = null,
    val sort: CollectionSort = CollectionSort.NAME,
) {
    /** Nothing is narrowing the grid, so an empty grid is not the filter's doing. */
    val isDefault: Boolean get() = rarity == null && sort == CollectionSort.NAME
}

/**
 * The figures above the tabs (#50). Filter-independent on purpose: a player
 * looking at their legendary cards is still 47/280 overall, and the catalogue
 * still has to know which of ALL their cards they own.
 *
 * [completion] comes from `GET /me`, where the database computed it, and is
 * never recomputed here — counting the loaded items would count one page.
 *
 * [totalCopies] cannot come from the same place: `total_owned` is distinct
 * cards, and the contract has no unfiltered copy count. It is summed from an
 * **unfiltered** `GET /me/collection`, which is also where [ownedIds] comes
 * from. Summing the filtered read instead would show "31 cards in total"
 * while the player holds 50.
 */
data class Progress(
    val completion: CompletionDto? = null,
    /** Every card the player owns, whatever the filter. Drives the catalogue's silhouettes. */
    val ownedIds: Set<String> = emptySet(),
    /** Copies in hand, duplicates included. Always >= completion.owned. */
    val totalCopies: Int = 0,
)

data class InventoryUiState(
    val tab: InventoryTab = InventoryTab.COLLECTION,
    val filters: InventoryFilters = InventoryFilters(),
    val progress: Progress = Progress(),
    /**
     * Bumped on every filter change, and never otherwise.
     *
     * It does two jobs. A request in flight compares it on arrival and drops
     * its answer if it no longer matches, so a fast series of taps cannot let
     * a slow earlier response overwrite a later one. And the grid watches it
     * to scroll back to the top — only on a real change, which is what tells
     * that apart from coming back from a card page, where the scroll position
     * must survive.
     */
    val filterGeneration: Int = 0,
    val collection: CollectionPane = CollectionPane(),
    val catalogue: CataloguePane = CataloguePane(),
) {
    /**
     * How many cards the current filter matched, or null while unknown.
     *
     * The catalogue reads the response's `total`, which the server computes
     * with the same filter clauses as the page itself. The collection has no
     * such number: `total_owned` is **deliberately unfiltered** server-side
     * (it is half of a progress pair with `total_cards`, see CLAUDE.md), so
     * using it here would print "47" under a filter that matched 5. The
     * collection comes down unpaginated, so its own item count IS the
     * complete filtered count.
     */
    val resultCount: Int?
        get() = when (tab) {
            InventoryTab.COLLECTION -> if (collection.loaded) collection.items.size else null
            InventoryTab.CATALOGUE -> catalogue.total
        }

    /** The visible pane answered, and the answer is empty. */
    val visiblePaneIsEmpty: Boolean
        get() = when (tab) {
            InventoryTab.COLLECTION -> collection.isEmpty
            InventoryTab.CATALOGUE -> catalogue.isEmpty
        }
}
