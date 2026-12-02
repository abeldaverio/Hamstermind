package kr.ac.cau.hamstermind.auth

/** Where the app stands on authentication. Decides the landing screen (#31). */
sealed interface SessionState {

    /**
     * The stored token is being checked at startup. Mandatory: deciding before
     * the check is what makes the logged-in screen flash for a frame before
     * bouncing to Login.
     */
    data object Loading : SessionState

    /**
     * Logged in. Also the state when the token could not be checked because
     * the server was unreachable at startup: the token is trusted until a call
     * proves it dead, rather than logging out someone whose only problem is
     * the network. Screens load the profile themselves (GET /me).
     */
    data object Authenticated : SessionState

    /**
     * Logged out. [expired] is true when the session ended on its own (a 401
     * mid-use, or an invalid token at startup) rather than by a logout, so the
     * user is told instead of being dropped on Login with no explanation.
     */
    data class Unauthenticated(val expired: Boolean = false) : SessionState
}
