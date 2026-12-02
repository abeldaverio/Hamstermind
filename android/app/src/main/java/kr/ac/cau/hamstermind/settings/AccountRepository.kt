package kr.ac.cau.hamstermind.settings

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kr.ac.cau.hamstermind.auth.TokenStore
import kr.ac.cau.hamstermind.net.ApiResult
import kr.ac.cau.hamstermind.net.HamstermindApi
import kr.ac.cau.hamstermind.net.dto.DeleteMeRequest
import kr.ac.cau.hamstermind.net.dto.MeDto
import kr.ac.cau.hamstermind.net.dto.PatchMeRequest

/**
 * The account's Update and Delete (#67). An interface so the ViewModel can be
 * tested with a fake.
 */
interface AccountRepository {
    suspend fun loadMe(): ApiResult<MeDto>
    suspend fun updateMe(body: PatchMeRequest): ApiResult<MeDto>

    /** On success the token is ALREADY wiped when this returns. */
    suspend fun deleteAccount(password: String): ApiResult<Unit>
}

class ApiAccountRepository(
    private val api: HamstermindApi,
    private val tokens: TokenStore,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : AccountRepository {

    override suspend fun loadMe(): ApiResult<MeDto> = api.getMe()

    override suspend fun updateMe(body: PatchMeRequest): ApiResult<MeDto> =
        api.updateMe(body).also { it.checkSessionOn401() }

    override suspend fun deleteAccount(password: String): ApiResult<Unit> {
        val result = api.deleteMe(DeleteMeRequest(password))
        if (result is ApiResult.Success) {
            // Wiped BEFORE the screen hears about it, hence before any
            // navigation: the token is still validly signed but points at
            // nobody, and anything sent with it now would be a confusing 401.
            withContext(io) { tokens.clear() }
        }
        result.checkSessionOn401()
        return result
    }

    /**
     * PATCH and DELETE /me are `@ChecksPassword`: their 401 is left to the
     * screen, because it usually means "the password you typed is wrong" and
     * a typo must not log anyone out. But the server answers the same 401 when
     * the token itself is dead (account deleted from another device, database
     * reset), and then the user would be told "wrong password" forever.
     *
     * So a 401 here is followed by one GET /me. A live session answers 200 and
     * the screen shows "wrong password"; a dead one answers 401, which the
     * UnauthorizedInterceptor turns into the usual "Session expired" and the
     * navigation to Login. One extra request, only on a failure.
     *
     * This also settles a DELETE whose 204 was lost on the way back: the
     * retry gets a 401 (no such user any more), the probe gets one too, and
     * the user lands on Login, which is where a deleted account belongs.
     */
    private suspend fun ApiResult<*>.checkSessionOn401() {
        if (this is ApiResult.ApiError && httpStatus == 401) api.getMe()
    }
}
