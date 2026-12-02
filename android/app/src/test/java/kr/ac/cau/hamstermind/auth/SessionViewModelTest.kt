package kr.ac.cau.hamstermind.auth

import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kr.ac.cau.hamstermind.net.ApiErrorCode
import kr.ac.cau.hamstermind.net.ApiResult
import kr.ac.cau.hamstermind.net.dto.ByRarityDto
import kr.ac.cau.hamstermind.net.dto.CompletionDto
import kr.ac.cau.hamstermind.net.dto.MeDto
import kr.ac.cau.hamstermind.net.dto.RarityProgressDto
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SessionViewModelTest {

    private class MemoryTokens(var token: String? = null) : TokenStore {
        override fun save(token: String) { this.token = token }
        override fun get() = token
        override fun clear() { token = null }
    }

    private val dispatcher = UnconfinedTestDispatcher()
    private val events = MutableSharedFlow<String?>(extraBufferCapacity = 16)

    private val me = RarityProgressDto(0, 0).let { p ->
        MeDto("id", "gauthier", "a@b.com", 3, 60, null, CompletionDto(0, 280, 0.0, ByRarityDto(p, p, p, p)))
    }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun session(tokens: TokenStore, check: ApiResult<MeDto>) =
        SessionViewModel(tokens, { check }, events, io = dispatcher)

    // --- startup ------------------------------------------------------------

    @Test
    fun `no token goes straight to Login without calling the server`() {
        var called = false
        val vm = SessionViewModel(MemoryTokens(), { called = true; ApiResult.Success(me) }, events, dispatcher)
        assertEquals(SessionState.Unauthenticated(expired = false), vm.state.value)
        assertEquals(false, called)
    }

    @Test
    fun `a valid token goes straight to Authenticated`() {
        val vm = session(MemoryTokens("t"), ApiResult.Success(me))
        assertEquals(SessionState.Authenticated, vm.state.value)
    }

    @Test
    fun `an invalid token is wiped and lands on Login, told`() {
        val tokens = MemoryTokens("dead")
        val vm = session(tokens, ApiResult.ApiError(ApiErrorCode.INVALID_CREDENTIALS, "x", 401))
        assertEquals(SessionState.Unauthenticated(expired = true), vm.state.value)
        assertNull(tokens.token)
    }

    @Test
    fun `a 404 on GET me is an invalid session too`() {
        val tokens = MemoryTokens("orphan")
        val vm = session(tokens, ApiResult.ApiError(ApiErrorCode.NOT_FOUND, "x", 404))
        assertEquals(SessionState.Unauthenticated(expired = true), vm.state.value)
        assertNull(tokens.token)
    }

    @Test
    fun `server unreachable at startup keeps the session and the token`() {
        val tokens = MemoryTokens("t")
        val vm = session(tokens, ApiResult.NetworkError(IOException("down")))
        assertEquals(SessionState.Authenticated, vm.state.value)
        assertEquals("t", tokens.token)
    }

    @Test
    fun `a 500 at startup keeps the session`() {
        val tokens = MemoryTokens("t")
        val vm = session(tokens, ApiResult.ApiError(ApiErrorCode.INTERNAL_ERROR, "x", 500))
        assertEquals(SessionState.Authenticated, vm.state.value)
        assertEquals("t", tokens.token)
    }

    // --- in use -------------------------------------------------------------

    @Test
    fun `logout wipes the token and is not an expiry`() {
        val tokens = MemoryTokens("t")
        val vm = session(tokens, ApiResult.Success(me))
        vm.logout()
        assertEquals(SessionState.Unauthenticated(expired = false), vm.state.value)
        assertNull(tokens.token)
    }

    @Test
    fun `sign in after logout`() {
        val vm = session(MemoryTokens(), ApiResult.Success(me))
        vm.onSignedIn()
        assertEquals(SessionState.Authenticated, vm.state.value)
    }

    @Test
    fun `three simultaneous 401s end the session once`() = runTest(dispatcher) {
        val tokens = MemoryTokens("t")
        val vm = session(tokens, ApiResult.Success(me))
        val seen = mutableListOf<SessionState>()
        val job = launch { vm.state.collect { seen += it } }

        repeat(3) { events.emit("t") }
        advanceUntilIdle()

        assertEquals(1, seen.count { it == SessionState.Unauthenticated(expired = true) })
        assertNull(tokens.token)
        job.cancel()
    }

    @Test
    fun `a late 401 for an old token does not end the new session`() {
        val tokens = MemoryTokens("new-token")
        val vm = session(tokens, ApiResult.Success(me))
        events.tryEmit("old-token")
        assertEquals(SessionState.Authenticated, vm.state.value)
        assertEquals("new-token", tokens.token)
    }

    @Test
    fun `a 401 while logged out changes nothing`() {
        val vm = session(MemoryTokens(), ApiResult.Success(me))
        events.tryEmit(null)
        assertEquals(SessionState.Unauthenticated(expired = false), vm.state.value)
    }

    @Test
    fun `the expiry message is shown once`() {
        val vm = session(MemoryTokens("t"), ApiResult.Success(me))
        events.tryEmit("t")
        assertEquals(SessionState.Unauthenticated(expired = true), vm.state.value)
        vm.onExpiryShown()
        assertEquals(SessionState.Unauthenticated(expired = false), vm.state.value)
    }
}
