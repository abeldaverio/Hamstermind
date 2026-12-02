package kr.ac.cau.hamstermind.auth

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kr.ac.cau.hamstermind.ClearSessionRule
import kr.ac.cau.hamstermind.MainActivity
import kr.ac.cau.hamstermind.apiIsUp
import kr.ac.cau.hamstermind.net.ApiResult
import kr.ac.cau.hamstermind.net.dto.LoginRequest
import kr.ac.cau.hamstermind.testApp
import kr.ac.cau.hamstermind.waitForText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.rules.RuleChain

/**
 * The session against the mock on the host. The activity is launched by hand,
 * AFTER each test has put the token store in the state it needs, since the
 * landing screen is decided at launch.
 */
@RunWith(AndroidJUnit4::class)
class SessionEndToEndTest {

    private val compose = createEmptyComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(ClearSessionRule()).around(compose)

    @Before
    fun requireApi() = assumeTrue("API not running on the host", apiIsUp())

    private fun validToken(): String = runBlocking {
        val result = testApp.api.login(LoginRequest("a@b.com", "password"))
        (result as ApiResult.Success).data.token
    }

    private fun launch(): ActivityScenario<MainActivity> = ActivityScenario.launch(MainActivity::class.java)

    @Test
    fun noTokenLandsOnLogin() {
        launch().use { compose.waitForText("Log in to your account") }
    }

    @Test
    fun aValidStoredTokenLandsStraightOnTheLoggedInScreen() {
        testApp.tokens.save(validToken())
        launch().use {
            compose.waitForText("Open a booster")
            compose.onNodeWithText("Log in to your account").assertDoesNotExist()
        }
    }

    @Test
    fun anInvalidStoredTokenLandsOnLoginAndIsWiped() {
        // Validly shaped, not signed by the server: what a DB reset leaves behind.
        testApp.tokens.save("eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJub2JvZHkifQ.bad-signature")
        launch().use {
            compose.waitForText("Log in to your account")
            compose.waitForText("Session expired")
            assertNull(testApp.tokens.get())
        }
    }

    @Test
    fun logoutWipesTheTokenAndBackDoesNotReturn() {
        testApp.tokens.save(validToken())
        launch().use { scenario ->
            compose.waitForText("Open a booster")
            compose.onNodeWithText("Log out").performClick()
            compose.waitForText("Log in to your account")
            assertNull(testApp.tokens.get())
            compose.onNodeWithText("Session expired", substring = true).assertDoesNotExist()

            // Back leaves the app rather than returning to the logged-in screen.
            var activity: MainActivity? = null
            scenario.onActivity { activity = it }
            Espresso.pressBackUnconditionally()
            compose.waitForIdle()
            assertTrue(activity!!.isFinishing || activity!!.isDestroyed)
        }
    }

    @Test
    fun threeParallel401sMidUseLogOutOnceWithOneMessage() {
        testApp.tokens.save(validToken())
        launch().use {
            compose.waitForText("Open a booster")

            // The token goes bad while the app is in use, then three calls
            // fail together, the way three screens' loads would.
            testApp.tokens.save("eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJub2JvZHkifQ.revoked")
            runBlocking {
                listOf(
                    async { testApp.api.getMe() },
                    async { testApp.api.getCollection() },
                    async { testApp.api.listHamsters() },
                ).awaitAll()
            }

            compose.waitForText("Log in to your account")
            compose.waitForText("Session expired")
            assertEquals(
                1,
                compose.onAllNodes(androidx.compose.ui.test.hasText("Session expired", substring = true))
                    .fetchSemanticsNodes().size,
            )
            assertNull(testApp.tokens.get())
        }
    }

    @Test
    fun aRelaunchAfterLoginSkipsLogin() {
        launch().use { compose.waitForText("Log in to your account") }
        // Logged in during the first launch, by the app's own repository.
        runBlocking { testApp.authRepository.login("a@b.com", "password") }
        assertNotNull(testApp.tokens.get())

        launch().use { compose.waitForText("Open a booster") }
    }
}
