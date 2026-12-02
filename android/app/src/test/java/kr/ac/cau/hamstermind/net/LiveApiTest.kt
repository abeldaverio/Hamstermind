package kr.ac.cau.hamstermind.net

import kotlinx.coroutines.runBlocking
import kr.ac.cau.hamstermind.net.dto.CollectionSort
import kr.ac.cau.hamstermind.net.dto.DeleteMeRequest
import kr.ac.cau.hamstermind.net.dto.LoginRequest
import kr.ac.cau.hamstermind.net.dto.PatchMeRequest
import kr.ac.cau.hamstermind.net.dto.Rarity
import kr.ac.cau.hamstermind.net.dto.RegisterRequest
import kr.ac.cau.hamstermind.net.dto.ShowcasePutRequest
import kr.ac.cau.hamstermind.net.dto.ShowcaseSlotInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/**
 * The 12 endpoints against a RUNNING API, real JSON from the server rather
 * than hand-written examples. Skipped unless asked for:
 *
 * ```
 * cd api && MOCK=1 npm run dev          # in another terminal
 * cd android && HAMSTERMIND_API_URL=http://localhost:3000/ ./gradlew testDebugUnitTest --tests '*LiveApiTest*'
 * ```
 *
 * Written for the mock's triggers (api/README.md, "Triggers"): password
 * `password`, `taken@example.com`, `GET /users/nobody`. The pack counter of the
 * mock lives in memory: openPack() fails with NO_PACK_AVAILABLE after four
 * openings, restart the mock to reset it.
 */
class LiveApiTest {

    private val baseUrl: String? = System.getenv("HAMSTERMIND_API_URL")
    private var token: String? = null
    private lateinit var api: HamstermindApi

    @Before
    fun setUp() {
        assumeTrue("HAMSTERMIND_API_URL not set, live test skipped", baseUrl != null)
        api = Network.createApi({ token }, baseUrl = baseUrl!!, logBodies = false)
    }

    private fun <T> ApiResult<T>.ok(): T {
        assertTrue("expected Success, got $this", this is ApiResult.Success)
        return (this as ApiResult.Success).data
    }

    private fun ApiResult<*>.code() = (this as ApiResult.ApiError).code

    @Test
    fun `auth flow and its error triggers`() = runBlocking {
        assertEquals(ApiErrorCode.INVALID_CREDENTIALS, api.getMe().code())

        val auth = api.register(RegisterRequest("new@example.com", "newbie", "password")).ok()
        assertTrue(auth.token.isNotEmpty())

        assertEquals(
            ApiErrorCode.EMAIL_TAKEN,
            api.register(RegisterRequest("taken@example.com", "someone", "password")).code(),
        )
        assertEquals(
            ApiErrorCode.PSEUDO_TAKEN,
            api.register(RegisterRequest("other@example.com", "taken", "password")).code(),
        )
        assertEquals(
            ApiErrorCode.INVALID_CREDENTIALS,
            api.login(LoginRequest("a@b.com", "wrong")).code(),
        )

        token = api.login(LoginRequest("a@b.com", "password")).ok().token
        val me = api.getMe().ok()
        assertTrue(me.completion.byRarity.legendary.total >= 0)
    }

    @Test
    fun `every other endpoint parses the server's real JSON`() = runBlocking {
        token = api.login(LoginRequest("a@b.com", "password")).ok().token

        api.updateMe(PatchMeRequest(showcaseTitle = PatchMeRequest.TitleUpdate.Clear)).ok()
        assertEquals(
            ApiErrorCode.INVALID_CREDENTIALS,
            api.updateMe(PatchMeRequest(currentPassword = "wrong", newPassword = "longenough")).code(),
        )

        val page = api.listHamsters(rarity = Rarity.ULTRA_RARE, pageSize = 100).ok()
        assertTrue(page.items.all { it.rarity == Rarity.ULTRA_RARE })
        assertEquals(ApiErrorCode.VALIDATION_ERROR, api.listHamsters(pageSize = 1000).code())

        val all = api.listHamsters(pageSize = 100).ok().items
        api.getHamster(all.first().id).ok()

        val collection = api.getCollection(sort = CollectionSort.OBTAINED).ok()
        val owned = collection.items.map { it.hamster.id }

        val showcase = api.replaceShowcase(
            ShowcasePutRequest(title = null, slots = listOf(ShowcaseSlotInput(1, owned.first()))),
        ).ok()
        assertEquals(1, showcase.slots.single().position)
        assertEquals(
            ApiErrorCode.DUPLICATE_CARD,
            api.replaceShowcase(
                ShowcasePutRequest(
                    title = "x",
                    slots = listOf(ShowcaseSlotInput(1, owned.first()), ShowcaseSlotInput(2, owned.first())),
                ),
            ).code(),
        )
        assertEquals(ApiResult.Success(Unit), api.clearShowcaseSlot(1))
        // The mock keeps no showcase state: its fixture fills 1, 2, 5 and 9.
        assertEquals(ApiErrorCode.NOT_FOUND, api.clearShowcaseSlot(3).code())

        when (val pack = api.openPack()) {
            is ApiResult.Success -> assertEquals(5, pack.data.cards.size)
            else -> assertEquals(ApiErrorCode.NO_PACK_AVAILABLE, pack.code())
        }

        api.getPublicProfile("gauthier").ok()
        assertEquals(ApiErrorCode.NOT_FOUND, api.getPublicProfile("nobody").code())

        assertEquals(ApiErrorCode.INVALID_CREDENTIALS, api.deleteMe(DeleteMeRequest("wrong")).code())
        assertEquals(ApiResult.Success(Unit), api.deleteMe(DeleteMeRequest("password")))
    }
}
