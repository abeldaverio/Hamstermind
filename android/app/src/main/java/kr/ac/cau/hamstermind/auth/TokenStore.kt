package kr.ac.cau.hamstermind.auth

import kr.ac.cau.hamstermind.net.TokenProvider

/**
 * Where the session token lives between launches. One instance per process,
 * owned by `HamstermindApp`.
 *
 * Only the token is ever stored, never the password: the token lasts 30 days,
 * and keeping a password around to "log back in automatically" would turn a
 * leaked device into a leaked password.
 *
 * All three methods are synchronous and safe from any thread. [get] is served
 * from memory after the first call, which is what lets `AuthInterceptor` read
 * it on OkHttp's network thread without `runBlocking`.
 *
 * [save] and [clear] write to disk before returning (and [save] encrypts):
 * call them from `Dispatchers.IO`, not from the main thread.
 */
interface TokenStore : TokenProvider {
    fun save(token: String)
    fun get(): String?

    /** Logout, a 401 on a protected route (#31), account deletion (#67). */
    fun clear()

    override fun currentToken(): String? = get()
}
