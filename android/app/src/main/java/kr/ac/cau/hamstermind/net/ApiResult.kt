package kr.ac.cau.hamstermind.net

import java.io.IOException

/**
 * What every call in [HamstermindApi] returns. No call throws for an HTTP error
 * or a network failure, so a screen handles the three outcomes with one `when`
 * and cannot forget a `try`.
 *
 * ```
 * when (val result = api.getMe()) {
 *     is ApiResult.Success -> show(result.data)
 *     is ApiResult.ApiError -> when (result.code) { ... }
 *     is ApiResult.NetworkError -> showServerUnreachable()
 * }
 * ```
 */
sealed interface ApiResult<out T> {

    /** 2xx. For the two 204 endpoints, [data] is [Unit]. */
    data class Success<out T>(val data: T) : ApiResult<T>

    /**
     * The server answered with an error. [code] is one of the frozen codes of
     * `api/src/errors.ts`, or [ApiErrorCode.UNKNOWN] when the body was not the
     * API's `{ code, message }` (a proxy's HTML page, an empty 502...).
     *
     * [message] is the server's English text: fine for logs, but screens should
     * pick their own wording from [code].
     */
    data class ApiError(
        val code: ApiErrorCode,
        val message: String,
        val httpStatus: Int,
    ) : ApiResult<Nothing>

    /**
     * No HTTP answer at all: server down, no network, timeout. Kept apart from
     * [ApiError] on purpose: "server unreachable" is not something the API
     * said, and must not be shown as if it were.
     */
    data class NetworkError(val cause: IOException) : ApiResult<Nothing>
}

/** The data on success, `null` otherwise. For call sites that only care about the happy path. */
fun <T> ApiResult<T>.getOrNull(): T? = (this as? ApiResult.Success)?.data
