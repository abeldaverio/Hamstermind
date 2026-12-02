package kr.ac.cau.hamstermind.net.dto

import kotlinx.serialization.Serializable

/**
 * The single error body of the API, at every status. `code` stays a String
 * here and is mapped to `ApiErrorCode` by `ErrorMapper`, so a code this build
 * does not know yet becomes UNKNOWN instead of failing the parse.
 */
@Serializable
data class ApiErrorDto(
    val code: String,
    val message: String,
)
