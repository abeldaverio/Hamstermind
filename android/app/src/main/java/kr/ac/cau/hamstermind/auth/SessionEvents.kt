package kr.ac.cau.hamstermind.auth

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kr.ac.cau.hamstermind.net.UnauthorizedListener

/**
 * The bridge from `net/`'s UnauthorizedInterceptor, on OkHttp's threads, to
 * the SessionViewModel on the main thread. One per process, in HamstermindApp.
 *
 * Each event carries the token the failing request sent; see
 * [SessionViewModel] for how three simultaneous 401s become one logout.
 */
class SessionEvents : UnauthorizedListener {

    // tryEmit never blocks the network thread; a burst larger than the
    // buffer drops the oldest, which loses nothing since any one of them is
    // enough to end the session.
    private val _expired = MutableSharedFlow<String?>(
        extraBufferCapacity = 16,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val expired: SharedFlow<String?> = _expired.asSharedFlow()

    override fun onUnauthorized(sentToken: String?) {
        _expired.tryEmit(sentToken)
    }
}
