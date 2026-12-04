package kr.ac.cau.hamstermind.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kr.ac.cau.hamstermind.HamstermindApp
import kr.ac.cau.hamstermind.net.ApiErrorCode
import kr.ac.cau.hamstermind.net.ApiResult
import kr.ac.cau.hamstermind.net.dto.CollectionDto
import kr.ac.cau.hamstermind.net.dto.HamsterDto
import kr.ac.cau.hamstermind.net.dto.MeDto
import kr.ac.cau.hamstermind.net.dto.PublicProfileDto
import kr.ac.cau.hamstermind.net.dto.Rarity
import kr.ac.cau.hamstermind.net.dto.ShowcaseDto
import kr.ac.cau.hamstermind.net.dto.ShowcasePutRequest
import kr.ac.cau.hamstermind.net.dto.ShowcaseSlotInput

/**
 * The 3x3 showcase editor (#56).
 *
 * ## Why opening it costs three reads
 *
 * The frozen contract has no `GET /me/showcase`. The only way to read a
 * showcase back is `GET /users/{pseudo}`, which is public and therefore keyed
 * by pseudo rather than by token — so the pseudo has to come from `GET /me`
 * first, and the two cannot be parallel. `GET /me/collection` is what the
 * picker offers, and that one does run alongside.
 *
 * ## Why every edit stays here
 *
 * `PUT /me/showcase` replaces the whole showcase. Saving on each tap would
 * send nine replacements for one session and could leave the grid stuck
 * half-composed if one of them failed. One request, at Save.
 */
class ShowcaseEditorViewModel(
    private val loadMe: suspend () -> ApiResult<MeDto>,
    private val loadProfile: suspend (pseudo: String) -> ApiResult<PublicProfileDto>,
    private val loadCollection: suspend () -> ApiResult<CollectionDto>,
    private val saveShowcase: suspend (ShowcasePutRequest) -> ApiResult<ShowcaseDto>,
) : ViewModel() {

    private val _state = MutableStateFlow(ShowcaseEditorUiState())
    val state: StateFlow<ShowcaseEditorUiState> = _state.asStateFlow()

    private var saveJob: Job? = null

    init {
        load()
    }

    fun retryLoad() = load()

    private fun load() {
        _state.value = ShowcaseEditorUiState(loading = true)
        viewModelScope.launch {
            coroutineScope {
                val collection = async { loadCollection() }
                val me = loadMe()

                val profile = when (me) {
                    is ApiResult.Success -> loadProfile(me.data.pseudo)
                    is ApiResult.NetworkError -> {
                        collection.await()
                        return@coroutineScope fail(EditorLoadError.ServerUnreachable)
                    }
                    is ApiResult.ApiError -> {
                        collection.await()
                        return@coroutineScope fail(EditorLoadError.Unexpected(me.httpStatus))
                    }
                }

                val owned = collection.await()
                val showcase = when (profile) {
                    is ApiResult.Success -> profile.data.showcase
                    is ApiResult.NetworkError -> return@coroutineScope fail(EditorLoadError.ServerUnreachable)
                    is ApiResult.ApiError -> return@coroutineScope fail(EditorLoadError.Unexpected(profile.httpStatus))
                }

                // The collection is allowed to fail on its own: the grid is
                // still readable and still saveable, the picker simply has
                // nothing to offer until the screen is reopened.
                val ownedCards = (owned as? ApiResult.Success)?.data?.items?.map { it.hamster } ?: emptyList()
                val slots = showcase.slots.associate { it.position to it.hamster }
                val title = showcase.title.orEmpty()

                _state.value = ShowcaseEditorUiState(
                    loading = false,
                    title = title,
                    slots = slots,
                    owned = ownedCards,
                    baselineTitle = title,
                    baselineSlots = slots,
                )
            }
        }
    }

    private fun fail(error: EditorLoadError) {
        _state.value = ShowcaseEditorUiState(loading = false, loadError = error)
    }

    // ── composing ───────────────────────────────────────────────────────────

    fun openPicker(position: Int) {
        _state.update { it.copy(picking = position, pickerFilters = PickerFilters()) }
    }

    fun closePicker() = _state.update { it.copy(picking = null) }

    fun setPickerQuery(query: String) =
        _state.update { it.copy(pickerFilters = it.pickerFilters.copy(query = query)) }

    fun setPickerRarity(rarity: Rarity?) = _state.update {
        val current = it.pickerFilters.rarity
        it.copy(pickerFilters = it.pickerFilters.copy(rarity = if (current == rarity) null else rarity))
    }

    /**
     * Places a card at the position the picker was opened for.
     *
     * A card already on another position is **moved**, not duplicated. The
     * backend forbids neither — its key is `(user_id, position)` — so this is
     * a product decision, and moving is the one that cannot surprise: the
     * picker labels a placed card with the position it is on, so the player
     * sees where it will come from before tapping. Copying it instead would
     * spend two of nine slots on one picture, which nobody means to do.
     */
    fun pick(hamster: HamsterDto) {
        val position = _state.value.picking ?: return
        _state.update { current ->
            val without = current.slots.filterValues { it.id != hamster.id }
            current.copy(slots = without + (position to hamster), picking = null, saveError = null)
        }
    }

    fun clear(position: Int) = _state.update { it.copy(slots = it.slots - position, saveError = null) }

    fun setTitle(title: String) = _state.update {
        // Cut here rather than let the server answer 422: the limit is part
        // of the contract and the field can simply refuse the 129th character.
        it.copy(title = title.take(SHOWCASE_TITLE_MAX), saveError = null)
    }

    fun dismissSaveError() = _state.update { it.copy(saveError = null) }

    // ── saving ──────────────────────────────────────────────────────────────

    /** One request, whatever happens. A second tap while the first is in flight does nothing. */
    fun save() {
        if (saveJob?.isActive == true) return
        val current = _state.value
        if (current.loading || current.loadError != null) return

        saveJob = viewModelScope.launch {
            _state.update { it.copy(saving = true, saveError = null) }

            val body = ShowcasePutRequest(
                // An empty field means "no title", which the contract spells
                // as null, not as "".
                title = current.title.trim().ifEmpty { null },
                // Only the filled positions, each carrying its real 1..9 key.
                slots = current.slots.entries
                    .sortedBy { it.key }
                    .map { (position, hamster) -> ShowcaseSlotInput(position, hamster.id) },
            )

            when (val result = saveShowcase(body)) {
                is ApiResult.Success -> _state.update {
                    val saved = result.data.slots.associate { slot -> slot.position to slot.hamster }
                    it.copy(
                        saving = false,
                        // The server's own answer is adopted: it is the
                        // authority on both the slots and the score.
                        slots = saved,
                        title = result.data.title.orEmpty(),
                        baselineSlots = saved,
                        baselineTitle = result.data.title.orEmpty(),
                        savedScore = result.data.score,
                        saveError = null,
                    )
                }
                // Nothing below touches `slots` or `title`: the composition
                // the player just made stays exactly where it is.
                is ApiResult.ApiError -> _state.update {
                    it.copy(saving = false, saveError = result.asSaveError())
                }
                is ApiResult.NetworkError -> _state.update {
                    it.copy(saving = false, saveError = SaveError.ServerUnreachable)
                }
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val api = (this[APPLICATION_KEY] as HamstermindApp).api
                ShowcaseEditorViewModel(
                    loadMe = { api.getMe() },
                    loadProfile = { pseudo -> api.getPublicProfile(pseudo) },
                    loadCollection = { api.getCollection() },
                    saveShowcase = { body -> api.replaceShowcase(body) },
                )
            }
        }
    }
}

private fun ApiResult.ApiError.asSaveError(): SaveError = when (code) {
    ApiErrorCode.CARD_NOT_OWNED -> SaveError.CardNotOwned
    ApiErrorCode.DUPLICATE_POSITION -> SaveError.DuplicatePosition
    else -> SaveError.Unexpected(httpStatus)
}
