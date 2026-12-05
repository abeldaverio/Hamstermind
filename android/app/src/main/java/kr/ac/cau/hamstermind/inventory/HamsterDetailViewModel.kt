package kr.ac.cau.hamstermind.inventory

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kr.ac.cau.hamstermind.HamstermindApp
import kr.ac.cau.hamstermind.net.ApiErrorCode
import kr.ac.cau.hamstermind.net.ApiResult
import kr.ac.cau.hamstermind.net.dto.CollectionDto
import kr.ac.cau.hamstermind.net.dto.HamsterDto

/**
 * Loads one card and whether the player owns it.
 *
 * ## Why the collection is re-read instead of being passed in
 *
 * The grid cell that opens this page already holds a `HamsterDto`, and in the
 * collection tab it holds the `amount` too, so both could travel as navigation
 * arguments. They do not, for two reasons:
 *
 * - the **catalogue** tab has no ownership information at all, yet a card
 *   shown there may well be owned, so the argument would be missing exactly
 *   where it is most interesting;
 * - the page is also reachable from a pack reveal and from the showcase
 *   (EPIC-7), and will be reachable by deep link, where nothing is in memory.
 *
 * One `id` argument and two calls covers every entry point with no special
 * case. It costs one extra request on a screen the player opened deliberately.
 * There is no `GET /me/collection/{id}` in the frozen contract, so the whole
 * collection is what there is to read.
 *
 * The two calls run **in parallel**: they do not depend on each other, and the
 * page is not useful until the first of them answers anyway.
 */
class HamsterDetailViewModel(
    private val hamsterId: String,
    private val loadHamster: suspend (String) -> ApiResult<HamsterDto>,
    private val loadCollection: suspend () -> ApiResult<CollectionDto>,
) : ViewModel() {

    private val _state = MutableStateFlow(HamsterDetailUiState())
    val state: StateFlow<HamsterDetailUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun retry() = load()

    private fun load() {
        _state.value = HamsterDetailUiState(loading = true)
        viewModelScope.launch {
            coroutineScope {
                val card = async { loadHamster(hamsterId) }
                val collection = async { loadCollection() }
                val cardResult = card.await()
                val ownership = collection.await().ownershipOf(hamsterId)

                _state.value = when (cardResult) {
                    is ApiResult.Success -> HamsterDetailUiState(
                        loading = false,
                        hamster = cardResult.data,
                        ownership = ownership,
                    )
                    is ApiResult.ApiError -> HamsterDetailUiState(
                        loading = false,
                        // NOT_FOUND gets its own wording: "this card does not
                        // exist" is a different thing to tell someone than
                        // "something went wrong".
                        error = if (cardResult.code == ApiErrorCode.NOT_FOUND) {
                            DetailError.NotFound
                        } else {
                            DetailError.Unexpected(cardResult.httpStatus)
                        },
                    )
                    is ApiResult.NetworkError -> HamsterDetailUiState(
                        loading = false,
                        error = DetailError.ServerUnreachable,
                    )
                }
            }
        }
    }

    companion object {
        /**
         * The id comes from the navigation route rather than from a
         * `SavedStateHandle`: the destination composable already has the typed
         * route in hand, so reading it back out of a bundle would only add a
         * way to get the key wrong.
         */
        fun factory(hamsterId: String): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val api = (this[APPLICATION_KEY] as HamstermindApp).api
                HamsterDetailViewModel(
                    hamsterId = hamsterId,
                    loadHamster = { id -> api.getHamster(id) },
                    loadCollection = { api.getCollection() },
                )
            }
        }
    }
}

/**
 * A failed collection read gives `null`, not [Ownership.NotOwned]: the two
 * mean different things, and only one of them is something we know.
 */
private fun ApiResult<CollectionDto>.ownershipOf(hamsterId: String): Ownership? {
    val items = (this as? ApiResult.Success)?.data?.items ?: return null
    val owned = items.firstOrNull { it.hamster.id == hamsterId } ?: return Ownership.NotOwned
    return Ownership.Owned(amount = owned.amount, firstObtainedAt = owned.firstObtainedAt)
}
