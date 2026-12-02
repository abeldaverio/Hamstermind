package kr.ac.cau.hamstermind.net

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import kr.ac.cau.hamstermind.HamstermindApp
import kr.ac.cau.hamstermind.net.dto.RegisterRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The parts of net/ only a device can check: the INTERNET permission, the
 * cleartext exception for 10.0.2.2 and the base URL, all through the app's
 * own client from HamstermindApp.
 *
 * Needs the API on the host: `cd api && MOCK=1 npm run dev`. Skipped, not
 * failed, when nothing answers, so the suite still runs without a backend.
 */
@RunWith(AndroidJUnit4::class)
class EmulatorNetworkTest {

    private val app = ApplicationProvider.getApplicationContext<HamstermindApp>()

    @Test
    fun registerAgainstTheHostApi() = runBlocking {
        val result = app.api.register(RegisterRequest("emulator@example.com", "emulator", "password"))
        assumeFalse("API not running on the host: $result", result is ApiResult.NetworkError)

        assertTrue("expected Success, got $result", result is ApiResult.Success)
        assertTrue((result as ApiResult.Success).data.token.isNotEmpty())

        val taken = app.api.register(RegisterRequest("taken@example.com", "emulator", "password"))
        assertEquals(ApiErrorCode.EMAIL_TAKEN, (taken as ApiResult.ApiError).code)
        assertEquals(409, taken.httpStatus)

        // Without a token GET /me is refused, with it it succeeds: the
        // interceptor is wired into the app's own client.
        app.tokens.token = null
        assertEquals(ApiErrorCode.INVALID_CREDENTIALS, (app.api.getMe() as ApiResult.ApiError).code)
        app.tokens.token = result.data.token
        assertTrue(app.api.getMe() is ApiResult.Success)
        app.tokens.token = null
    }
}
