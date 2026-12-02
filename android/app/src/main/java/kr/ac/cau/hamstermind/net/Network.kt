package kr.ac.cau.hamstermind.net

import android.util.Log
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import okhttp3.ConnectionPool
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Invocation
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import kr.ac.cau.hamstermind.BuildConfig

/**
 * Builds the [HamstermindApi]. Create ONE per process (see `HamstermindApp`):
 * each OkHttpClient owns a connection pool and threads.
 */
object Network {

    const val LOG_TAG = "HamstermindHttp"

    /**
     * The JSON settings for the whole contract.
     *
     * - `ignoreUnknownKeys`: a field the server adds later must not crash an
     *   installed app.
     * - `explicitNulls` stays at its default (true): `PUT /me/showcase` needs
     *   `"title": null` sent as such, the server rejects a missing key.
     * - `encodeDefaults` stays false. No request DTO has defaults except where
     *   leaving the field out is the point.
     * - No global snake_case naming strategy: it is still experimental, so every
     *   DTO carries explicit `@SerialName`s instead, checked by `DtoParsingTest`.
     */
    val json: Json = Json { ignoreUnknownKeys = true }

    fun createApi(
        tokens: TokenProvider,
        onUnauthorized: UnauthorizedListener = UnauthorizedListener {},
        baseUrl: String = ApiConfig.BASE_URL,
        logBodies: Boolean = BuildConfig.DEBUG,
    ): HamstermindApi {
        val apiUrl = baseUrl.toHttpUrl()

        val client = OkHttpClient.Builder()
            .connectTimeout(ApiConfig.CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(ApiConfig.READ_WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(ApiConfig.READ_WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .callTimeout(ApiConfig.CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .addInterceptor(AuthInterceptor(tokens, apiUrl))
            // After AuthInterceptor, so it sees the token the request carried.
            .addInterceptor(UnauthorizedInterceptor(onUnauthorized))
            .apply {
                // After the auth interceptor, so the log shows the header it
                // added. Debug only: BODY prints passwords and tokens to logcat.
                // An explicit logger: OkHttp's default one goes through its
                // platform logging, which logcat does not reliably show.
                // Filter with `adb logcat -s HamstermindHttp`.
                if (logBodies) {
                    addInterceptor(
                        HttpLoggingInterceptor { Log.d(LOG_TAG, it) }
                            .setLevel(HttpLoggingInterceptor.Level.BODY),
                    )
                }
            }
            .build()

        // Same interceptors and dispatcher, different rules: see NonIdempotent.
        //
        // Its OWN pool, keeping no idle connection: every such call opens a
        // fresh one. Reusing a pooled connection is a race with the server's
        // keep-alive timeout (Node closes idle sockets after 5 s): the server
        // closes just as the request is written, the call fails having never
        // been processed, and with retries off the player is told the opening
        // "may have gone through" for nothing. Measured on the emulator before
        // this line existed. A fresh connection costs one TCP handshake per
        // opening and leaves only real network failures.
        val nonIdempotentClient = client.newBuilder()
            .connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS))
            .retryOnConnectionFailure(false)
            .readTimeout(ApiConfig.NON_IDEMPOTENT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .callTimeout(ApiConfig.NON_IDEMPOTENT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()

        // Picks the client per call, from the endpoint's annotation.
        val callFactory = okhttp3.Call.Factory { request ->
            val nonIdempotent = request.tag(Invocation::class.java)
                ?.method()
                ?.isAnnotationPresent(NonIdempotent::class.java) == true
            (if (nonIdempotent) nonIdempotentClient else client).newCall(request)
        }

        return Retrofit.Builder()
            .baseUrl(apiUrl)
            .callFactory(callFactory)
            .addCallAdapterFactory(ApiResultCallAdapterFactory(ErrorMapper(json)))
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(HamstermindApi::class.java)
    }
}
