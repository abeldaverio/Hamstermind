package kr.ac.cau.hamstermind.inventory

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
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
import kr.ac.cau.hamstermind.net.dto.HamsterDto
import kr.ac.cau.hamstermind.net.dto.HamsterListDto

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
    private val loadCollection: suspend () -> ApiResult<CollectionDto>,
    private val loadCataloguePage: suspend (page: Int, pageSize: Int) -> ApiResult<HamsterListDto>,
) : ViewModel() {

    private val _state = MutableStateFlow(InventoryUiState())
    val state: StateFlow<InventoryUiState> = _state.asStateFlow()

    private var collectionJob: Job? = null
    private var catalogueJob: Job? = null

    /** The screen became visible. See the note above on what gets re-read. */
    fun onStart() {
        refreshCollection()
        if (_state.value.catalogue.pagesLoaded == 0) loadFirstCataloguePage()
    }

    fun selectTab(tab: InventoryTab) {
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
        collectionJob = viewModelScope.launch {
            _state.update { it.copy(collection = it.collection.copy(loading = true, error = null)) }
            when (val result = loadCollection()) {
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
        _state.update {
            it.copy(
                catalogue = it.catalogue.copy(
                    loading = isFirst && it.catalogue.items.isEmpty(),
                    loadingMore = !isFirst,
                    error = null,
                ),
            )
        }
        when (val result = loadCataloguePage(page, CATALOGUE_PAGE_SIZE)) {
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
                    loadCollection = { api.getCollection() },
                    loadCataloguePage = { page, pageSize -> api.listHamsters(page = page, pageSize = pageSize) },
                )
            }
        }
    }
}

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
