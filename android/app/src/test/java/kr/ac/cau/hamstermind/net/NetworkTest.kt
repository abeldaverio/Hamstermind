package kr.ac.cau.hamstermind.net

import java.net.ServerSocket
import kotlinx.coroutines.runBlocking
import kr.ac.cau.hamstermind.net.dto.CollectionSort
import kr.ac.cau.hamstermind.net.dto.DeleteMeRequest
import kr.ac.cau.hamstermind.net.dto.LoginRequest
import kr.ac.cau.hamstermind.net.dto.Rarity
import kr.ac.cau.hamstermind.net.dto.RegisterRequest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.SocketEffect
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * net/ end to end against a real HTTP server on localhost: the real OkHttp
 * client, interceptors, Retrofit, call adapter and converter, as the app
 * builds them. Only the server is fake.
 */
class NetworkTest {

    private lateinit var server: MockWebServer
    private var token: String? = "the-token"
    private lateinit var api: HamstermindApi

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        api = Network.createApi(
            tokens = { token },
            baseUrl = server.url("/").toString(),
            logBodies = false,
        )
    }

    @After
    fun tearDown() = server.close()

    private fun respond(code: Int, body: String = "") =
        server.enqueue(
            MockResponse.Builder()
                .code(code)
                .apply { if (body.isNotEmpty()) setHeader("Content-Type", "application/json") }
                .body(body)
                .build(),
        )

    private val authJson =
        """{ "token": "eyJ.abc.def", "user": { "id": "7c9e", "pseudo": "gauthier", "email": "a@b.com" } }"""

    @Test
    fun `register success gives the token`() = runBlocking {
        respond(201, authJson)

        val result = api.register(RegisterRequest("a@b.com", "gauthier", "password"))

        assertEquals("eyJ.abc.def", (result as ApiResult.Success).data.token)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/auth/register", request.url.encodedPath)
    }

    @Test
    fun `an API error comes back as ApiError, not an exception`() = runBlocking {
        respond(409, """{ "code": "EMAIL_TAKEN", "message": "This email address is already registered." }""")

        val result = api.register(RegisterRequest("taken@example.com", "x", "password"))

        assertEquals(
            ApiResult.ApiError(ApiErrorCode.EMAIL_TAKEN, "This email address is already registered.", 409),
            result,
        )
    }

    @Test
    fun `a non-JSON error body is UNKNOWN`() = runBlocking {
        server.enqueue(
            MockResponse.Builder().code(502).setHeader("Content-Type", "text/html")
                .body("<html><body>Bad Gateway</body></html>").build(),
        )

        val result = api.getMe() as ApiResult.ApiError

        assertEquals(ApiErrorCode.UNKNOWN, result.code)
        assertEquals(502, result.httpStatus)
    }

    @Test
    fun `an empty error body is UNKNOWN`() = runBlocking {
        respond(500)
        assertEquals(ApiErrorCode.UNKNOWN, (api.getMe() as ApiResult.ApiError).code)
    }

    @Test
    fun `a code this build does not know is UNKNOWN, with the server's message kept`() = runBlocking {
        respond(422, """{ "code": "SOMETHING_NEW", "message": "new rule" }""")

        val result = api.getMe() as ApiResult.ApiError

        assertEquals(ApiErrorCode.UNKNOWN, result.code)
        assertEquals("new rule", result.message)
    }

    @Test
    fun `a stopped server is a NetworkError`() = runBlocking {
        // A port nothing listens on: grab a free one and release it.
        val deadPort = ServerSocket(0).use { it.localPort }
        val offline = Network.createApi({ token }, baseUrl = "http://127.0.0.1:$deadPort/", logBodies = false)

        val started = System.nanoTime()
        val result = offline.getMe()
        val seconds = (System.nanoTime() - started) / 1e9

        assertTrue("got $result", result is ApiResult.NetworkError)
        assertTrue("took ${seconds}s", seconds < 15)
    }

    // --- Authorization header ---------------------------------------------

    @Test
    fun `protected endpoints carry the bearer token`() = runBlocking {
        respond(401, """{ "code": "INVALID_CREDENTIALS", "message": "x" }""")
        api.getMe()
        assertEquals("Bearer the-token", server.takeRequest().headers["Authorization"])
    }

    @Test
    fun `the public endpoints never carry it`() = runBlocking {
        respond(200, authJson)
        respond(201, authJson)
        respond(404, """{ "code": "NOT_FOUND", "message": "x" }""")

        api.login(LoginRequest("a@b.com", "password"))
        api.register(RegisterRequest("a@b.com", "gauthier", "password"))
        api.getPublicProfile("nobody")

        repeat(3) { assertNull(server.takeRequest().headers["Authorization"]) }
    }

    @Test
    fun `no token stored means no header, never Bearer null`() = runBlocking {
        token = null
        respond(401, """{ "code": "INVALID_CREDENTIALS", "message": "x" }""")

        val result = api.getMe() as ApiResult.ApiError

        assertNull(server.takeRequest().headers["Authorization"])
        assertEquals(ApiErrorCode.INVALID_CREDENTIALS, result.code)
        assertEquals(401, result.httpStatus)
    }

    // --- request shapes ---------------------------------------------------

    @Test
    fun `query enums go out in their wire form`() = runBlocking {
        respond(200, """{ "items": [], "page": 2, "page_size": 10, "total": 0 }""")
        respond(200, """{ "items": [], "total_owned": 0, "total_cards": 280 }""")

        api.listHamsters(rarity = Rarity.ULTRA_RARE, page = 2, pageSize = 10)
        api.getCollection(sort = CollectionSort.OBTAINED)

        assertEquals("/hamsters?rarity=ultra-rare&page=2&page_size=10", server.takeRequest().target)
        assertEquals("/me/collection?sort=obtained", server.takeRequest().target)
    }

    @Test
    fun `DELETE me sends the password in the body and a 204 is Success Unit`() = runBlocking {
        respond(204)

        val result = api.deleteMe(DeleteMeRequest("password"))

        assertEquals(ApiResult.Success(Unit), result)
        val request = server.takeRequest()
        assertEquals("DELETE", request.method)
        assertEquals("""{"password":"password"}""", request.body?.utf8())
    }

    @Test
    fun `clearing a showcase slot is Success Unit`() = runBlocking {
        respond(204)
        assertEquals(ApiResult.Success(Unit), api.clearShowcaseSlot(3))
        assertEquals("/me/showcase/3", server.takeRequest().target)
    }

    @Test
    fun `opening a pack sends no body`() = runBlocking {
        respond(409, """{ "code": "NO_PACK_AVAILABLE", "message": "x" }""")

        val result = api.openPack() as ApiResult.ApiError

        assertEquals(ApiErrorCode.NO_PACK_AVAILABLE, result.code)
        assertEquals(0L, server.takeRequest().bodySize)
    }

    // --- NonIdempotent (#40) --------------------------------------------------

    @Test
    fun `a pack opening whose connection drops is never replayed`() = runBlocking {
        // OkHttp only replays on a REUSED connection that turns out dead, so
        // first put one in the pool.
        respond(204)
        api.clearShowcaseSlot(1)

        // The server reads the request, then the connection dies before any
        // response: the opening may well have happened server-side.
        server.enqueue(MockResponse.Builder().onResponseStart(SocketEffect.ShutdownConnection).build())
        // What a replay would get. It must never be asked for.
        respond(200, """{ "pack_opening_id": "p", "opened_at": "x", "cards": [], "pack_credit_left": 0, "next_pack_in_seconds": 1 }""")

        val result = api.openPack()

        assertTrue("got $result", result is ApiResult.NetworkError)
        assertEquals("one warm-up call + one opening, no replay", 2, server.requestCount)
    }
}
