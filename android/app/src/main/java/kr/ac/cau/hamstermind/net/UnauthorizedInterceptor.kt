package kr.ac.cau.hamstermind.net

import okhttp3.Interceptor
import okhttp3.Response
import retrofit2.Invocation

/**
 * Told when a call proves the session is dead. Called on OkHttp's network
 * thread: hand the event off, do not do work here.
 *
 * [sentToken] is the token that request carried (null if none). It lets the
 * receiver ignore a late 401 from a token that is no longer the current one —
 * a call that started before a logout and a new login, say.
 */
fun interface UnauthorizedListener {
    fun onUnauthorized(sentToken: String?)
}

/**
 * Marks an endpoint whose 401 can mean "the password you typed is wrong"
 * rather than "your session is dead": PATCH /me (current_password) and
 * DELETE /me (password). The server uses INVALID_CREDENTIALS for both, so
 * these 401s go to the screen that asked, and never log anyone out — a typo
 * in the delete-account dialog must not end the session (#67).
 */
@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class ChecksPassword

/**
 * THE single place a dead session is detected (#31), for every screen, B's and
 * C's alike: no ViewModel has to think about expired tokens.
 *
 * A 401 means the session is over, except on:
 * - [PublicEndpoint]s: the 401 of POST /auth/login is "wrong credentials", it
 *   belongs to the Login screen;
 * - [ChecksPassword] endpoints: see there.
 *
 * Covers a token that expired, a token whose user was deleted, and a token
 * orphaned by a database reset (`docker compose down -v`): all three are a 401
 * from the real API.
 *
 * The response is passed through untouched: the caller still gets its
 * ApiError and decides what to show while the session handling navigates away.
 */
internal class UnauthorizedInterceptor(
    private val listener: UnauthorizedListener,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)
        if (response.code != 401) return response

        val method = request.tag(Invocation::class.java)?.method()
        val exempt = method != null &&
            (method.isAnnotationPresent(PublicEndpoint::class.java) ||
                method.isAnnotationPresent(ChecksPassword::class.java))
        if (!exempt) {
            // The header as AuthInterceptor wrote it: this interceptor runs after it.
            listener.onUnauthorized(request.header("Authorization")?.removePrefix("Bearer "))
        }
        return response
    }
}
