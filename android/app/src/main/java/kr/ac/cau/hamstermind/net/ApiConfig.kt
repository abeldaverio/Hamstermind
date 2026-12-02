package kr.ac.cau.hamstermind.net

import kr.ac.cau.hamstermind.BuildConfig

/**
 * Where the API is. The value is set in `app/build.gradle.kts`, not here, so it
 * can be switched per build (`-PapiBaseUrl=...`) without touching code.
 *
 * Defaults to `http://10.0.2.2:3000/`: the host machine as seen from the
 * emulator. `localhost` would be the emulator itself and fails with a
 * "connection refused" that looks exactly like a backend that is not running.
 */
object ApiConfig {
    const val BASE_URL: String = BuildConfig.API_BASE_URL

    /**
     * Upper bound on one call, connection included. The OkHttp defaults let a
     * call to a stopped backend hang long enough that the app looks frozen,
     * which in dev happens every time the API is not running.
     */
    const val CALL_TIMEOUT_SECONDS: Long = 12
    const val CONNECT_TIMEOUT_SECONDS: Long = 5
    const val READ_WRITE_TIMEOUT_SECONDS: Long = 10

    /**
     * For [NonIdempotent] calls. Comfortable on purpose: when such a call
     * times out after the server has acted, the response is lost and the
     * player loses what they paid for.
     */
    const val NON_IDEMPOTENT_TIMEOUT_SECONDS: Long = 30
}
