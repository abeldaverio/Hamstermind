package kr.ac.cau.hamstermind.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kr.ac.cau.hamstermind.HamstermindApp
import kr.ac.cau.hamstermind.net.ApiErrorCode
import kr.ac.cau.hamstermind.net.ApiResult
import kr.ac.cau.hamstermind.net.dto.MeDto

/**
 * The session: decides the landing screen at startup, ends the session on
 * logout or when the server says it is dead.
 *
 * All state changes happen on the main thread, and the state is updated
 * BEFORE anything suspends. That is what makes the guard in [expire] hold:
 * three 401s arriving together are three events processed one after the
 * other, and only the first finds the session still open.
 */
class SessionViewModel(
    private val tokens: TokenStore,
    /** `api::getMe`: checks the stored token against the server. */
    private val checkToken: suspend () -> ApiResult<MeDto>,
    /** Tokens that a request carried and the server answered 401 to. */
    expiredTokens: Flow<String?>,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val _state = MutableStateFlow<SessionState>(SessionState.Loading)
    val state: StateFlow<SessionState> = _state.asStateFlow()

    init {
        viewModelScope.launch { expiredTokens.collect { expire(sentToken = it) } }
        viewModelScope.launch { restore() }
    }

    private suspend fun restore() {
        // The first read decrypts through the Keystore: not on the main thread.
        val token = withContext(io) { tokens.get() }
        if (token == null) {
            _state.value = SessionState.Unauthenticated()
            return
        }
        val result = checkToken()
        // A 401 also went through UnauthorizedInterceptor and may already
        // have ended the session; nothing more to do then.
        if (_state.value != SessionState.Loading) return

        _state.value = when (result) {
            is ApiResult.Success -> SessionState.Authenticated
            is ApiResult.ApiError -> when {
                // A deleted user is a 401 on the real API; the ticket asks
                // for 404 to be treated the same, should an implementation
                // ever answer that.
                result.code == ApiErrorCode.INVALID_CREDENTIALS || result.httpStatus == 404 -> {
                    withContext(io) { tokens.clear() }
                    SessionState.Unauthenticated(expired = true)
                }
                // A 500 says nothing about the token: keep the session.
                else -> SessionState.Authenticated
            }
            // Server unreachable: trust the token for now, see Authenticated.
            is ApiResult.NetworkError -> SessionState.Authenticated
        }
    }

    /** After a successful login or register: the token is already stored. */
    fun onSignedIn() {
        _state.value = SessionState.Authenticated
    }

    fun logout() {
        _state.value = SessionState.Unauthenticated(expired = false)
        viewModelScope.launch { withContext(io) { tokens.clear() } }
    }

    /** The "session expired" message has been shown; do not show it again. */
    fun onExpiryShown() {
        if (_state.value == SessionState.Unauthenticated(expired = true)) {
            _state.value = SessionState.Unauthenticated(expired = false)
        }
    }

    private suspend fun expire(sentToken: String?) {
        // Only an open session can expire: the 2nd and 3rd of three parallel
        // 401s find it already closed and stop here.
        if (_state.value != SessionState.Authenticated) return
        // A late 401 for a token that is no longer ours (a call started
        // before a logout + new login) says nothing about the current session.
        val current = withContext(io) { tokens.get() }
        if (sentToken != null && sentToken != current) return
        // Re-checked: the read above suspended, another event may have won.
        if (_state.value != SessionState.Authenticated) return

        _state.value = SessionState.Unauthenticated(expired = true)
        withContext(io) { tokens.clear() }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as HamstermindApp
                SessionViewModel(app.tokens, app.api::getMe, app.sessionEvents.expired)
            }
        }
    }
}
