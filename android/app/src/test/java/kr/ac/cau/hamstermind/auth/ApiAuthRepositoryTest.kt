package kr.ac.cau.hamstermind.auth

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kr.ac.cau.hamstermind.net.ApiErrorCode
import kr.ac.cau.hamstermind.net.ApiResult
import kr.ac.cau.hamstermind.net.Network
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class ApiAuthRepositoryTest {

    private class MemoryTokens : TokenStore {
        var token: String? = null
        override fun save(token: String) { this.token = token }
        override fun get() = token
        override fun clear() { token = null }
    }

    private lateinit var server: MockWebServer
    private val tokens = MemoryTokens()
    private lateinit var repo: ApiAuthRepository

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        val api = Network.createApi(tokens, baseUrl = server.url("/").toString(), logBodies = false)
        repo = ApiAuthRepository(api, tokens, Dispatchers.Unconfined)
    }

    @After
    fun tearDown() = server.close()

    private fun respond(code: Int, body: String) = server.enqueue(
        MockResponse.Builder().code(code).setHeader("Content-Type", "application/json").body(body).build(),
    )

    @Test
    fun `a successful register stores the token before returning the user`() = runBlocking {
        respond(201, """{ "token": "eyJ.t.k", "user": { "id": "1", "pseudo": "gauthier", "email": "a@b.com" } }""")

        val result = repo.register("a@b.com", "gauthier", "password")

        assertEquals("gauthier", (result as ApiResult.Success).data.pseudo)
        assertEquals("eyJ.t.k", tokens.get())
    }

    @Test
    fun `a refused register stores nothing`() = runBlocking {
        respond(409, """{ "code": "EMAIL_TAKEN", "message": "x" }""")

        val result = repo.register("taken@example.com", "gauthier", "password")

        assertEquals(ApiErrorCode.EMAIL_TAKEN, (result as ApiResult.ApiError).code)
        assertNull(tokens.get())
    }

    @Test
    fun `a successful login stores the token`() = runBlocking {
        respond(200, """{ "token": "eyJ.login", "user": { "id": "1", "pseudo": "gauthier", "email": "a@b.com" } }""")

        repo.login("a@b.com", "password")

        assertEquals("eyJ.login", tokens.get())
        assertEquals("/auth/login", server.takeRequest().url.encodedPath)
    }

    @Test
    fun `a refused login stores nothing`() = runBlocking {
        respond(401, """{ "code": "INVALID_CREDENTIALS", "message": "x" }""")

        val result = repo.login("a@b.com", "wrong")

        assertEquals(ApiErrorCode.INVALID_CREDENTIALS, (result as ApiResult.ApiError).code)
        assertNull(tokens.get())
    }
}
