package kr.ac.cau.hamstermind.net

import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Response
import retrofit2.Invocation

/**
 * Where the interceptor reads the token. Called on OkHttp's network thread for
 * every request, so it must be synchronous and cheap: an in-memory value, never
 * a suspending DataStore read (#28 keeps a memory cache for exactly this).
 */
fun interface TokenProvider {
    fun currentToken(): String?
}

/**
 * Marks an endpoint of [HamstermindApi] that must go out WITHOUT a token: the
 * three public routes of the contract. Declared on the endpoint rather than
 * matched on the URL, so the list lives next to the routes it describes.
 */
@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class PublicEndpoint

/**
 * Adds `Authorization: Bearer <token>` to every call to the API, except the
 * [PublicEndpoint]s.
 *
 * Three cases send no header at all:
 * - a public endpoint: the login screen must never send a stale token;
 * - no token stored: never `Bearer null`, which the server rejects and which
 *   would make logging in impossible;
 * - a request to another host. The token is only for our API, never for
 *   Instagram's image CDN, should this client ever be reused to load images.
 */
internal class AuthInterceptor(
    private val tokens: TokenProvider,
    private val apiUrl: HttpUrl,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()

        val isPublic = request.tag(Invocation::class.java)
            ?.method()
            ?.isAnnotationPresent(PublicEndpoint::class.java) == true
        val isOurApi = request.url.host == apiUrl.host && request.url.port == apiUrl.port
        if (isPublic || !isOurApi) return chain.proceed(request)

        val token = tokens.currentToken()
        if (token.isNullOrBlank()) return chain.proceed(request)

        return chain.proceed(
            request.newBuilder().header("Authorization", "Bearer $token").build(),
        )
    }
}
