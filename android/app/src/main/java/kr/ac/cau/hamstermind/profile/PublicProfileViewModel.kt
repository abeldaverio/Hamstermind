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
import kr.ac.cau.hamstermind.net.ApiErrorCode
import kr.ac.cau.hamstermind.net.ApiResult
import kr.ac.cau.hamstermind.net.dto.PublicProfileDto

/**
 * Looks another player up by pseudo.
 *
 * ## One call, and it leaves without a token
 *
 * `GET /users/{pseudo}` is annotated [kr.ac.cau.hamstermind.net.PublicEndpoint],
 * so [kr.ac.cau.hamstermind.net.AuthInterceptor] adds no `Authorization`
 * header. That is the ticket's pitfall, and it matters beyond tidiness: with a
 * token attached, the day someone moves the route back behind the JWT
 * middleware the app keeps working and nobody notices the contract broke — the
 * regression would only surface in the browser, during the presentation.
 *
 * ## Why the query lives here
 *
 * [query] is in the ViewModel rather than in a `rememberSaveable`: the field
 * and the result have to agree after a rotation, and a saved field above a lost
 * result is a screen showing one player's showcase under another's name.
 */
class PublicProfileViewModel(
    private val loadProfile: suspend (pseudo: String) -> ApiResult<PublicProfileDto>,
) : ViewModel() {

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _state = MutableStateFlow<PublicProfileUiState>(PublicProfileUiState.Idle)
    val state: StateFlow<PublicProfileUiState> = _state.asStateFlow()

    private var job: Job? = null

    /** The pseudo actually sent, so [retry] re-asks that question and not whatever is typed now. */
    private var submitted: String? = null

    fun onQueryChange(value: String) {
        _query.value = value
    }

    /**
     * A blank field is not a request. The rest is left to the server: the
     * client trims (a pseudo typed on a phone readily carries a trailing space,
     * and a space is not in the pseudo's character set) but does not re-decide
     * what a valid pseudo is — that rule lives in `api/src/schemas/identity.ts`
     * and a second copy here would be a second rule to keep in step.
     */
    fun search() {
        val pseudo = _query.value.trim()
        if (pseudo.isEmpty()) return
        submitted = pseudo
        start(pseudo)
    }

    /** Re-runs the last submitted lookup. Does nothing before the first one. */
    fun retry() {
        start(submitted ?: return)
    }

    private fun start(pseudo: String) {
        // Replaced, not skipped: unlike the profile's refresh, two searches are
        // two different questions, and the second is the one the player is
        // waiting for. Without the cancel, a slow first answer could land on
        // top of the second and show the wrong player.
        job?.cancel()
        _state.value = PublicProfileUiState.Loading
        job = viewModelScope.launch {
            _state.value = when (val result = loadProfile(pseudo)) {
                is ApiResult.Success -> PublicProfileUiState.Content(
                    pseudo = result.data.pseudo,
                    createdAt = result.data.createdAt,
                    completionPercent = result.data.completionPercent,
                    showcaseTitle = result.data.showcase.title,
                    slots = showcaseSlotsByPosition(result.data.showcase.slots),
                    score = result.data.showcase.score,
                )
                is ApiResult.NetworkError -> PublicProfileUiState.Unreachable
                is ApiResult.ApiError -> when (result.code) {
                    ApiErrorCode.NOT_FOUND -> PublicProfileUiState.NotFound
                    ApiErrorCode.VALIDATION_ERROR -> PublicProfileUiState.InvalidPseudo
                    else -> PublicProfileUiState.Failed(result.httpStatus)
                }
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val api = (this[APPLICATION_KEY] as HamstermindApp).api
                PublicProfileViewModel(loadProfile = { pseudo -> api.getPublicProfile(pseudo) })
            }
        }
    }
}
