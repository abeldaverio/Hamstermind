package kr.ac.cau.hamstermind.net

import kr.ac.cau.hamstermind.net.dto.AuthResponse
import kr.ac.cau.hamstermind.net.dto.CollectionDto
import kr.ac.cau.hamstermind.net.dto.CollectionSort
import kr.ac.cau.hamstermind.net.dto.DeleteMeRequest
import kr.ac.cau.hamstermind.net.dto.HamsterDto
import kr.ac.cau.hamstermind.net.dto.HamsterListDto
import kr.ac.cau.hamstermind.net.dto.LoginRequest
import kr.ac.cau.hamstermind.net.dto.MeDto
import kr.ac.cau.hamstermind.net.dto.PackOpeningDto
import kr.ac.cau.hamstermind.net.dto.PatchMeRequest
import kr.ac.cau.hamstermind.net.dto.PublicProfileDto
import kr.ac.cau.hamstermind.net.dto.Rarity
import kr.ac.cau.hamstermind.net.dto.RegisterRequest
import kr.ac.cau.hamstermind.net.dto.ShowcaseDto
import kr.ac.cau.hamstermind.net.dto.ShowcasePutRequest
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.HTTP
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * The 12 endpoints of the frozen contract (`api/src/routes/index.ts`), in
 * contract order. All declared now, implemented on the server or not, so the
 * inventory and profile screens never have to reopen this shared file.
 *
 * Paths have NO leading slash: `@GET("/me")` would resolve against the host
 * root and drop any path in the base URL.
 *
 * Every call returns [ApiResult] and never throws for an HTTP or network
 * error. Protected endpoints get the token from [AuthInterceptor]; the three
 * public ones are marked [PublicEndpoint]. A 401 anywhere else ends the
 * session through [UnauthorizedInterceptor], except on the two endpoints
 * marked [ChecksPassword], where it means a wrong password.
 */
interface HamstermindApi {

    // --- auth -------------------------------------------------------------

    /** 201. Errors: EMAIL_TAKEN, PSEUDO_TAKEN (409), VALIDATION_ERROR (422). */
    @PublicEndpoint
    @POST("auth/register")
    suspend fun register(@Body body: RegisterRequest): ApiResult<AuthResponse>

    /** 200. Errors: INVALID_CREDENTIALS (401) — same for a wrong password and an unknown email. */
    @PublicEndpoint
    @POST("auth/login")
    suspend fun login(@Body body: LoginRequest): ApiResult<AuthResponse>

    // --- me ---------------------------------------------------------------

    /** 200. A 401 here means the stored token is dead: the session is over. */
    @GET("me")
    suspend fun getMe(): ApiResult<MeDto>

    /** 200 with the updated profile. Errors: INVALID_CREDENTIALS (wrong current_password), EMAIL_TAKEN, PSEUDO_TAKEN, VALIDATION_ERROR. */
    @ChecksPassword
    @PATCH("me")
    suspend fun updateMe(@Body body: PatchMeRequest): ApiResult<MeDto>

    /**
     * 204 -> `Success(Unit)`. Errors: INVALID_CREDENTIALS (wrong password).
     * `@HTTP` because Retrofit's `@DELETE` refuses a body, and this one needs
     * the password. After a 204 the token is still signed but points at
     * nobody: clear it.
     */
    @ChecksPassword
    @HTTP(method = "DELETE", path = "me", hasBody = true)
    suspend fun deleteMe(@Body body: DeleteMeRequest): ApiResult<Unit>

    // --- catalogue --------------------------------------------------------

    /** 200. Null parameters are left out of the URL. Server defaults: page 1, page_size 50, max 100. */
    @GET("hamsters")
    suspend fun listHamsters(
        @Query("rarity") rarity: Rarity? = null,
        @Query("tag") tag: String? = null,
        @Query("page") page: Int? = null,
        @Query("page_size") pageSize: Int? = null,
    ): ApiResult<HamsterListDto>

    /** 200. Errors: NOT_FOUND (404), VALIDATION_ERROR (422: not a UUID). */
    @GET("hamsters/{id}")
    suspend fun getHamster(@Path("id") id: String): ApiResult<HamsterDto>

    /** 200. Server default sort: name. */
    @GET("me/collection")
    suspend fun getCollection(
        @Query("rarity") rarity: Rarity? = null,
        @Query("tag") tag: String? = null,
        @Query("sort") sort: CollectionSort? = null,
    ): ApiResult<CollectionDto>

    // --- packs ------------------------------------------------------------

    /**
     * 200, always 5 cards. Errors: NO_PACK_AVAILABLE (409).
     * No body, by contract. Spends a credit: never retry it automatically
     * after a NetworkError, the first attempt may have gone through (#40).
     * [NonIdempotent]: OkHttp will not replay it either.
     */
    @NonIdempotent
    @POST("me/packs/open")
    suspend fun openPack(): ApiResult<PackOpeningDto>

    // --- showcase ---------------------------------------------------------

    /** 200. Replaces the whole showcase. Errors (422): CARD_NOT_OWNED, DUPLICATE_POSITION, DUPLICATE_CARD. */
    @PUT("me/showcase")
    suspend fun replaceShowcase(@Body body: ShowcasePutRequest): ApiResult<ShowcaseDto>

    /** 204 -> `Success(Unit)`. Errors: NOT_FOUND (slot already empty), VALIDATION_ERROR (outside 1..9). */
    @DELETE("me/showcase/{position}")
    suspend fun clearShowcaseSlot(@Path("position") position: Int): ApiResult<Unit>

    // --- users ------------------------------------------------------------

    /** 200. Public, no token. Errors: NOT_FOUND (unknown pseudo). */
    @PublicEndpoint
    @GET("users/{pseudo}")
    suspend fun getPublicProfile(@Path("pseudo") pseudo: String): ApiResult<PublicProfileDto>
}
