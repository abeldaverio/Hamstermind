package kr.ac.cau.hamstermind.inventory

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kr.ac.cau.hamstermind.HamstermindApp
import kr.ac.cau.hamstermind.net.ApiResult
import kr.ac.cau.hamstermind.net.dto.CollectionDto
import kr.ac.cau.hamstermind.net.dto.CollectionSort
import kr.ac.cau.hamstermind.net.dto.HamsterDto
import kr.ac.cau.hamstermind.net.dto.HamsterListDto
import kr.ac.cau.hamstermind.net.dto.MeDto
import kr.ac.cau.hamstermind.net.dto.Rarity

/**
 * The inventory's two panes.
 *
 * ## What is re-read, and when
 *
 * They are not refreshed alike on purpose, because they do not change alike:
 *
 * - **My collection** is re-read on every [onStart]. Coming back from the
 *   booster screen is exactly when it is stale — five cards were just added —
 *   and a player who opens a pack and then looks at their collection must not
 *   have to pull to refresh to see them.
 * - **The catalogue** is loaded once and then left alone. The 280 cards are
 *   seeded data: they do not move while the app is open, and re-reading six
 *   pages on every return to the screen would cost six requests and the
 *   player's scroll position for nothing.
 *
 * A refresh keeps the current items on screen and only raises `loading`, so
 * returning to the screen never blanks a grid that was already filled.
 *
 * ## Why the API comes in as two function values
 *
 * `loadCollection` and `loadCataloguePage` rather than a [HamstermindApi]:
 * every test below drives pagination, failure and recovery with plain lambdas,
 * with no Retrofit, no MockWebServer and no device.
 */
class InventoryViewModel(
    private val savedState: SavedStateHandle,
    private val loadCollection: suspend (rarity: Rarity?, sort: CollectionSort) -> ApiResult<CollectionDto>,
    private val loadCataloguePage: suspend (page: Int, pageSize: Int, rarity: Rarity?) -> ApiResult<HamsterListDto>,
    private val loadMe: suspend () -> ApiResult<MeDto>,
) : ViewModel() {

    private val _state = MutableStateFlow(
        InventoryUiState(tab = savedState.readTab(), filters = savedState.readFilters()),
    )
    val state: StateFlow<InventoryUiState> = _state.asStateFlow()

    private var collectionJob: Job? = null
    private var catalogueJob: Job? = null
    private var completionJob: Job? = null

    /** The screen became visible. See the note above on what gets re-read. */
    fun onStart() {
        // Completion moves when a booster is opened, which is exactly what
        // the player just came back from. `GET /me` is the only source: the
        // database counted it, and counting the loaded items would count a
        // page.
        refreshCompletion()
        refreshCollection()
        if (_state.value.catalogue.pagesLoaded == 0) loadFirstCataloguePage()
    }

    private fun refreshCompletion() {
        if (completionJob?.isActive == true) return
        completionJob = viewModelScope.launch {
            val result = loadMe()
            if (result is ApiResult.Success) {
                _state.update { it.copy(progress = it.progress.copy(completion = result.data.completion)) }
            }
            // A failed `GET /me` leaves the previous figures standing rather
            // than blanking the header: the grids below are the screen, and
            // they have their own error handling.
        }
    }

    fun selectTab(tab: InventoryTab) {
        savedState[KEY_TAB] = tab.name
        _state.update { it.copy(tab = tab) }
        // A tab the player has never opened has nothing in it yet; one they
        // have is left exactly as they left it, scroll included.
        when (tab) {
            InventoryTab.COLLECTION -> if (!_state.value.collection.loaded) refreshCollection()
            InventoryTab.CATALOGUE -> if (_state.value.catalogue.pagesLoaded == 0) loadFirstCataloguePage()
        }
    }

    /** The visible tab's Retry button. Clears the error, which also re-arms pagination. */
    fun retry() {
        when (_state.value.tab) {
            InventoryTab.COLLECTION -> refreshCollection()
            InventoryTab.CATALOGUE -> {
                val pane = _state.value.catalogue
                _state.update { it.copy(catalogue = it.catalogue.copy(error = null)) }
                // Retry the page that failed: the first one if nothing is
                // loaded, otherwise the next one, so the pages already held
                // are not asked for again.
                if (pane.pagesLoaded == 0) loadFirstCataloguePage() else loadMore()
            }
        }
    }

    /** A rarity chip. Passing the chip that is already on deselects it. */
    fun selectRarity(rarity: Rarity?) {
        val current = _state.value.filters
        applyFilters(current.copy(rarity = if (current.rarity == rarity) null else rarity))
    }

    fun selectSort(sort: CollectionSort) {
        applyFilters(_state.value.filters.copy(sort = sort))
    }

    /** The "Reset filters" button on the filtered empty state. Clears both axes. */
    fun resetFilters() = applyFilters(InventoryFilters())

    /**
     * Re-asks the server, rather than narrowing what is on screen.
     *
     * Filtering the loaded pages locally is the trap this ticket names: the
     * catalogue holds whatever pages the player happened to scroll through,
     * so "legendary" over 2 loaded pages would show 4 cards and call it 4,
     * when the answer is 10. Both panes are therefore emptied and asked again
     * from page 1.
     *
     * Only the visible pane is re-fetched. The other one is left cleared, and
     * [selectTab] loads it when the player actually goes there — a filter
     * change should not cost two requests when one of them may never be
     * looked at.
     */
    private fun applyFilters(filters: InventoryFilters) {
        if (filters == _state.value.filters) return

        savedState[KEY_RARITY] = filters.rarity?.name
        savedState[KEY_SORT] = filters.sort.name

        // The answers in flight were asked under the old filter. Cancelling
        // is what normally stops them; `filterGeneration` below is the guard
        // for a response that is already past its suspension point.
        collectionJob?.cancel()
        catalogueJob?.cancel()

        _state.update {
            it.copy(
                filters = filters,
                filterGeneration = it.filterGeneration + 1,
                collection = CollectionPane(totalCards = it.collection.totalCards),
                catalogue = CataloguePane(),
            )
        }

        when (_state.value.tab) {
            InventoryTab.COLLECTION -> refreshCollection()
            InventoryTab.CATALOGUE -> loadFirstCataloguePage()
        }
    }

    /** The grid is close to its end. Safe to call often: it drops what it cannot act on. */
    fun loadMore() {
        val pane = _state.value.catalogue
        if (!pane.canLoadMore) return
        // Both guards are needed. `canLoadMore` reads flags that are only
        // raised once the coroutine body runs, so two calls in the same frame
        // would both get past it and fetch the same page twice. The job is
        // active from `launch`, so it closes that window.
        if (catalogueJob?.isActive == true) return
        catalogueJob = viewModelScope.launch { fetchCataloguePage(pane.pagesLoaded + 1) }
    }

    private fun loadFirstCataloguePage() {
        if (catalogueJob?.isActive == true) return
        catalogueJob = viewModelScope.launch { fetchCataloguePage(1) }
    }

    private fun refreshCollection() {
        if (collectionJob?.isActive == true) return
        val generation = _state.value.filterGeneration
        val filters = _state.value.filters
        collectionJob = viewModelScope.launch {
            _state.update { it.copy(collection = it.collection.copy(loading = true, error = null)) }

            // The collection is always read unfiltered first. The owned-id
            // set the catalogue needs, and the copy count in the header, must
            // not be narrowed by a chip: `total_owned` stays unfiltered
            // server-side but the amounts do not, so a filtered read would
            // claim "31 cards in total" for a player holding 50.
            //
            // When no rarity is selected this same answer IS the pane,
            // already in the order asked for, so the ordinary case still
            // costs one request.
            val everything = loadCollection(null, filters.sort)
            if (_state.value.filterGeneration != generation) return@launch
            if (everything is ApiResult.Success) {
                _state.update {
                    it.copy(
                        progress = it.progress.copy(
                            ownedIds = everything.data.items.mapTo(HashSet()) { item -> item.hamster.id },
                            totalCopies = everything.data.items.sumOf { item -> item.amount },
                        ),
                    )
                }
            }

            val result = if (filters.rarity == null) {
                everything
            } else {
                loadCollection(filters.rarity, filters.sort)
            }
            if (_state.value.filterGeneration != generation) return@launch
            when (result) {
                is ApiResult.Success -> _state.update {
                    it.copy(
                        collection = it.collection.copy(
                            items = result.data.items,
                            totalOwned = result.data.totalOwned,
                            totalCards = result.data.totalCards,
                            loaded = true,
                            loading = false,
                            error = null,
                        ),
                    )
                }
                // The items already on screen are kept: a failed refresh shows
                // an error over the collection, it does not empty it.
                is ApiResult.ApiError -> _state.update {
                    it.copy(collection = it.collection.copy(loading = false, error = result.asInventoryError()))
                }
                is ApiResult.NetworkError -> _state.update {
                    it.copy(collection = it.collection.copy(loading = false, error = InventoryError.ServerUnreachable))
                }
            }
        }
    }

    private suspend fun fetchCataloguePage(page: Int) {
        val isFirst = page == 1
        val generation = _state.value.filterGeneration
        val rarity = _state.value.filters.rarity
        _state.update {
            it.copy(
                catalogue = it.catalogue.copy(
                    loading = isFirst && it.catalogue.items.isEmpty(),
                    loadingMore = !isFirst,
                    error = null,
                ),
            )
        }
        val result = loadCataloguePage(page, CATALOGUE_PAGE_SIZE, rarity)
        // The filter moved on while this page was in flight. Writing these
        // items now would put cards from the previous rarity into the grid.
        if (_state.value.filterGeneration != generation) return
        when (result) {
            is ApiResult.Success -> _state.update {
                val pane = it.catalogue
                val merged = if (isFirst) result.data.items else pane.items.plusNew(result.data.items)
                it.copy(
                    catalogue = pane.copy(
                        items = merged,
                        pagesLoaded = page,
                        total = result.data.total,
                        loading = false,
                        loadingMore = false,
                        // A short page means the server has no more. "Added
                        // nothing new" catches the rest: see CataloguePane.
                        exhausted = result.data.items.size < CATALOGUE_PAGE_SIZE ||
                            (!isFirst && merged.size == pane.items.size),
                        error = null,
                    ),
                )
            }
            is ApiResult.ApiError -> _state.update {
                it.copy(
                    catalogue = it.catalogue.copy(
                        loading = false,
                        loadingMore = false,
                        error = result.asInventoryError(),
                    ),
                )
            }
            is ApiResult.NetworkError -> _state.update {
                it.copy(
                    catalogue = it.catalogue.copy(
                        loading = false,
                        loadingMore = false,
                        error = InventoryError.ServerUnreachable,
                    ),
                )
            }
        }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val api = (this[APPLICATION_KEY] as HamstermindApp).api
                InventoryViewModel(
                    savedState = createSavedStateHandle(),
                    loadCollection = { rarity, sort -> api.getCollection(rarity = rarity, sort = sort) },
                    // `rarity` is left out of the URL when null rather than
                    // sent empty: `?rarity=` is a 422 from zod, not "no
                    // filter". Retrofit drops a null @Query, which is exactly
                    // that behaviour, so nothing extra is needed here.
                    loadCataloguePage = { page, pageSize, rarity ->
                        api.listHamsters(rarity = rarity, page = page, pageSize = pageSize)
                    },
                    loadMe = { api.getMe() },
                )
            }
        }
    }
}

private const val KEY_RARITY = "inventory_rarity"
private const val KEY_SORT = "inventory_sort"
private const val KEY_TAB = "inventory_tab"

/**
 * Enums are stored by [Enum.name], not by their wire value, and read back with
 * a lookup that returns null instead of throwing. A handle restored after
 * process death can hold a value written by a previous version of the app;
 * `valueOf` on one of those would crash the screen on open, which is a steep
 * price for a filter chip.
 */
private fun SavedStateHandle.readTab() =
    get<String>(KEY_TAB)?.let { saved -> InventoryTab.entries.firstOrNull { it.name == saved } }
        ?: InventoryTab.COLLECTION

private fun SavedStateHandle.readFilters() = InventoryFilters(
    rarity = get<String>(KEY_RARITY)?.let { saved -> Rarity.entries.firstOrNull { it.name == saved } },
    sort = get<String>(KEY_SORT)?.let { saved -> CollectionSort.entries.firstOrNull { it.name == saved } }
        ?: CollectionSort.NAME,
)

private fun ApiResult.ApiError.asInventoryError() = InventoryError.Unexpected(httpStatus)

/**
 * Appends only the cards whose id is not already held.
 *
 * Without this, a page that is retried, or a page that shifted because a card
 * was added between two requests, puts the same id in the list twice — and the
 * grid is keyed by id, so a duplicate key is an
 * `IllegalArgumentException: Key ... was already used` at scroll time, not a
 * cosmetic glitch.
 */
internal fun List<HamsterDto>.plusNew(next: List<HamsterDto>): List<HamsterDto> {
    val held = mapTo(HashSet(size)) { it.id }
    return this + next.filterNot { it.id in held }
}
