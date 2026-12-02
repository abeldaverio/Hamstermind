package kr.ac.cau.hamstermind.settings

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kr.ac.cau.hamstermind.auth.TokenStore
import kr.ac.cau.hamstermind.net.ApiErrorCode
import kr.ac.cau.hamstermind.net.ApiResult
import kr.ac.cau.hamstermind.net.Network
import kr.ac.cau.hamstermind.net.UnauthorizedListener
import kr.ac.cau.hamstermind.net.dto.PatchMeRequest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The repository against the real client and a local server. */
class ApiAccountRepositoryTest {

    private class MemoryTokens(var token: String? = "eyJ.live.token") : TokenStore {
        override fun save(token: String) { this.token = token }
        override fun get() = token
        override fun clear() { token = null }
    }

    private lateinit var server: MockWebServer
    private val tokens = MemoryTokens()
    private val sessionEnded = mutableListOf<String?>()
    private lateinit var repo: ApiAccountRepository

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        val api = Network.createApi(
            tokens,
            onUnauthorized = UnauthorizedListener { sessionEnded += it },
            baseUrl = server.url("/").toString(),
            logBodies = false,
        )
        repo = ApiAccountRepository(api, tokens, Dispatchers.Unconfined)
    }

    @After
    fun tearDown() = server.close()

    private fun respond(code: Int, body: String? = null) = server.enqueue(
        MockResponse.Builder().code(code).apply {
            if (body != null) setHeader("Content-Type", "application/json").body(body)
        }.build(),
    )

    private val wrongPassword = """{ "code": "INVALID_CREDENTIALS", "message": "x" }"""
    private val me = """{ "id": "1", "pseudo": "g", "email": "a@b.com", "pack_credit": 3,
        "next_pack_in_seconds": 412, "showcase_title": null,
        "completion": { "owned": 0, "total": 280, "percent": 0.0, "by_rarity": {
          "common": { "owned": 0, "total": 145 }, "rare": { "owned": 0, "total": 86 },
          "ultra-rare": { "owned": 0, "total": 39 }, "legendary": { "owned": 0, "total": 10 } } } }"""

    @Test
    fun `a 204 wipes the token before returning`() = runBlocking {
        respond(204)

        val result = repo.deleteAccount("password")

        assertTrue(result is ApiResult.Success)
        assertNull(tokens.get())
        val request = server.takeRequest()
        assertEquals("DELETE", request.method)
        assertEquals("""{"password":"password"}""", request.body?.utf8())
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `a wrong password on a live session keeps the token and the session`() = runBlocking {
        respond(401, wrongPassword)
        respond(200, me) // the probe: the session is alive

        val result = repo.deleteAccount("wrong")

        assertEquals(ApiErrorCode.INVALID_CREDENTIALS, (result as ApiResult.ApiError).code)
        assertEquals("eyJ.live.token", tokens.get())
        assertTrue(sessionEnded.isEmpty())
        // Counted before taking: takeRequest() would block forever on a
        // probe that was never sent.
        assertEquals(2, server.requestCount)
        server.takeRequest()
        assertEquals("/me", server.takeRequest().url.encodedPath)
    }

    @Test
    fun `a 401 from a dead token ends the session through the probe`() = runBlocking {
        respond(401, wrongPassword)
        respond(401, wrongPassword) // the probe: the token itself is dead

        repo.updateMe(PatchMeRequest(pseudo = "gauthier2"))

        assertEquals(listOf<String?>("eyJ.live.token"), sessionEnded)
    }

    @Test
    fun `no probe when the call worked`() = runBlocking {
        respond(200, me)

        repo.updateMe(PatchMeRequest(pseudo = "g"))

        assertEquals(1, server.requestCount)
    }

    @Test
    fun `no probe on another error`() = runBlocking {
        respond(409, """{ "code": "PSEUDO_TAKEN", "message": "x" }""")

        repo.updateMe(PatchMeRequest(pseudo = "taken"))

        assertEquals(1, server.requestCount)
        assertTrue(sessionEnded.isEmpty())
    }
}
