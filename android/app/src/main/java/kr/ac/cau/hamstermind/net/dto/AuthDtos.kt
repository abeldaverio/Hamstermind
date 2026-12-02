package kr.ac.cau.hamstermind.net.dto

import kotlinx.serialization.Serializable

// Response DTOs in this package have NO default values, on purpose: a field
// missing from the JSON, or a typo in a @SerialName, then fails the parse
// loudly instead of silently yielding a default that looks like real data.

/** POST /auth/register. Server rules: pseudo 3-255 chars, password 8-200. */
@Serializable
data class RegisterRequest(
    val email: String,
    val pseudo: String,
    val password: String,
)

/** POST /auth/login. */
@Serializable
data class LoginRequest(
    val email: String,
    val password: String,
)

/** 201 of register, 200 of login. The token is usable immediately. */
@Serializable
data class AuthResponse(
    val token: String,
    val user: UserDto,
)

/** `PublicUser` in the spec. */
@Serializable
data class UserDto(
    val id: String,
    val pseudo: String,
    val email: String,
)
