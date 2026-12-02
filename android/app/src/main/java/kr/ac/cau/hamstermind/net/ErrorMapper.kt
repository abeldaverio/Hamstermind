package kr.ac.cau.hamstermind.net

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kr.ac.cau.hamstermind.net.dto.ApiErrorDto

/**
 * Turns a non-2xx response into an [ApiResult.ApiError].
 *
 * Every error from the API is `{ code, message }`, at every status. Anything
 * else — an empty body, a reverse proxy's HTML 502, truncated JSON — is not
 * the API speaking, and becomes [ApiErrorCode.UNKNOWN] rather than an
 * exception thrown into a screen.
 */
internal class ErrorMapper(private val json: Json) {

    fun map(httpStatus: Int, body: String?): ApiResult.ApiError {
        val parsed = body
            ?.takeIf { it.isNotBlank() }
            ?.let {
                try {
                    json.decodeFromString(ApiErrorDto.serializer(), it)
                } catch (_: SerializationException) {
                    null
                } catch (_: IllegalArgumentException) {
                    null
                }
            }
            ?: return ApiResult.ApiError(ApiErrorCode.UNKNOWN, "HTTP $httpStatus", httpStatus)

        return ApiResult.ApiError(ApiErrorCode.fromWire(parsed.code), parsed.message, httpStatus)
    }
}
