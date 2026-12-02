package kr.ac.cau.hamstermind.auth

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kr.ac.cau.hamstermind.net.ApiResult
import kr.ac.cau.hamstermind.net.HamstermindApi
import kr.ac.cau.hamstermind.net.dto.AuthResponse
import kr.ac.cau.hamstermind.net.dto.LoginRequest
import kr.ac.cau.hamstermind.net.dto.RegisterRequest
import kr.ac.cau.hamstermind.net.dto.UserDto

/**
 * The account calls, with the token handled here rather than in each screen:
 * a successful register stores the token before the screen hears about it,
 * so the next screen's first call is already authenticated.
 *
 * An interface so the ViewModels can be tested with a fake.
 */
interface AuthRepository {
    suspend fun register(email: String, pseudo: String, password: String): ApiResult<UserDto>
    suspend fun login(email: String, password: String): ApiResult<UserDto>
}

class ApiAuthRepository(
    private val api: HamstermindApi,
    private val tokens: TokenStore,
    // TokenStore.save() encrypts and writes to disk before returning.
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : AuthRepository {

    override suspend fun register(email: String, pseudo: String, password: String): ApiResult<UserDto> =
        api.register(RegisterRequest(email = email, pseudo = pseudo, password = password)).storeToken()

    override suspend fun login(email: String, password: String): ApiResult<UserDto> =
        api.login(LoginRequest(email = email, password = password)).storeToken()

    private suspend fun ApiResult<AuthResponse>.storeToken(): ApiResult<UserDto> = when (this) {
        is ApiResult.Success -> {
            withContext(io) { tokens.save(data.token) }
            ApiResult.Success(data.user)
        }
        is ApiResult.ApiError -> this
        is ApiResult.NetworkError -> this
    }
}
