package kr.ac.cau.hamstermind.net

import kotlinx.coroutines.runBlocking
import kr.ac.cau.hamstermind.net.dto.DeleteMeRequest
import kr.ac.cau.hamstermind.net.dto.LoginRequest
import kr.ac.cau.hamstermind.net.dto.PatchMeRequest
import kr.ac.cau.hamstermind.net.dto.RegisterRequest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class UnauthorizedInterceptorTest {

    private lateinit var server: MockWebServer
    private lateinit var api: HamstermindApi
    private val reported = mutableListOf<String?>()
    private var token: String? = "current-token"

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        api = Network.createApi(
            tokens = { token },
            onUnauthorized = { reported += it },
            baseUrl = server.url("/").toString(),
            logBodies = false,
        )
    }

    @After
    fun tearDown() = server.close()

    private fun respond401() = server.enqueue(
        MockResponse.Builder().code(401).setHeader("Content-Type", "application/json")
            .body("""{ "code": "INVALID_CREDENTIALS", "message": "x" }""").build(),
    )

    @Test
    fun `a 401 on a protected route reports the token it carried`() = runBlocking {
        respond401()
        val result = api.getMe()

        assertEquals(listOf<String?>("current-token"), reported)
        // The caller still gets its error: the interceptor only reports.
        assertEquals(ApiErrorCode.INVALID_CREDENTIALS, (result as ApiResult.ApiError).code)
    }

    @Test
    fun `a 401 with no token stored is reported too`() = runBlocking {
        token = null
        respond401()
        api.getCollection()
        assertEquals(listOf<String?>(null), reported)
    }

    @Test
    fun `the 401 of login and register is wrong credentials, not a dead session`() = runBlocking {
        respond401(); respond401()
        api.login(LoginRequest("a@b.com", "wrong"))
        api.register(RegisterRequest("a@b.com", "x", "password"))
        assertEquals(emptyList<String?>(), reported)
    }

    @Test
    fun `a wrong password on PATCH or DELETE me does not end the session`() = runBlocking {
        respond401(); respond401()
        api.updateMe(PatchMeRequest(currentPassword = "wrong", newPassword = "newpassword"))
        api.deleteMe(DeleteMeRequest("wrong"))
        assertEquals(emptyList<String?>(), reported)
    }

    @Test
    fun `other statuses are not reported`() = runBlocking {
        listOf(200, 403, 404, 409, 500).forEach {
            server.enqueue(MockResponse.Builder().code(it).body("{}").build())
            // An endpoint with no response body, so a 200 with "{}" parses.
            api.clearShowcaseSlot(1)
        }
        assertEquals(emptyList<String?>(), reported)
    }
}
