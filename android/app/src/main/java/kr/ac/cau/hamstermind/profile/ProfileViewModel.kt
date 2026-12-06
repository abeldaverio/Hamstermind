package kr.ac.cau.hamstermind.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kr.ac.cau.hamstermind.HamstermindApp
import kr.ac.cau.hamstermind.net.ApiResult
import kr.ac.cau.hamstermind.net.dto.MeDto
import kr.ac.cau.hamstermind.net.dto.PublicProfileDto

/**
 * Reads the two calls behind the profile.
 *
 * ## The order is forced, not a missed parallelisation
 *
 * `GET /users/{pseudo}` is keyed by the pseudo, and the pseudo arrives in
 * `GET /me`. So the second call cannot start before the first answers. (The
 * card page parallelises its two calls precisely because neither needs the
 * other.)
 *
 * ## Why the profile calls the public endpoint on itself
 *
 * The ticket expects `GET /me` to be enough. It is not, and twice over: `/me`
 * carries `showcase_title` but **not the showcase**, and it carries no
 * `created_at` at all. `GET /users/{pseudo}` is the only read path for both,
 * which is also why there is no `GET /me/showcase` to call instead.
 */
class ProfileViewModel(
    private val loadMe: suspend () -> ApiResult<MeDto>,
    private val loadProfile: suspend (pseudo: String) -> ApiResult<PublicProfileDto>,
) : ViewModel() {

    private val _state = MutableStateFlow<ProfileUiState>(ProfileUiState.Loading)
    val state: StateFlow<ProfileUiState> = _state.asStateFlow()

    private var job: Job? = null

    /**
     * Called on every ON_START, so returning from the editor shows the
     * showcase that was actually saved. A load already in flight is left
     * alone rather than restarted: two ON_STARTs in a row (a configuration
     * change during the first fetch) would otherwise fire four requests.
     */
    fun load() {
        if (job?.isActive == true) return
        job = viewModelScope.launch {
            // Only the first load shows the spinner. A refresh on the way back
            // from the editor keeps the old showcase on screen until the new
            // one arrives, instead of blanking a screen the player is reading.
            if (_state.value !is ProfileUiState.Content) _state.value = ProfileUiState.Loading

            val me = loadMe()
            if (me !is ApiResult.Success) {
                _state.value = me.failureState()
                return@launch
            }
            when (val profile = loadProfile(me.data.pseudo)) {
                is ApiResult.Success -> _state.value = ProfileUiState.Content(
                    pseudo = me.data.pseudo,
                    createdAt = profile.data.createdAt,
                    completion = me.data.completion,
                    // Both calls read the same column; /me is the one that is
                    // authoritative for the account, so it wins.
                    showcaseTitle = me.data.showcaseTitle,
                    slots = showcaseSlotsByPosition(profile.data.showcase.slots),
                    score = profile.data.showcase.score,
                )
                else -> _state.value = profile.failureState()
            }
        }
    }

    private fun ApiResult<*>.failureState(): ProfileUiState =
        if (this is ApiResult.NetworkError) ProfileUiState.Unreachable else ProfileUiState.Error

    fun retry() {
        job?.cancel()
        job = null
        _state.value = ProfileUiState.Loading
        load()
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val api = (this[APPLICATION_KEY] as HamstermindApp).api
                ProfileViewModel(
                    loadMe = { api.getMe() },
                    loadProfile = { pseudo -> api.getPublicProfile(pseudo) },
                )
            }
        }
    }
}
