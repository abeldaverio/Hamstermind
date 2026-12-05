package kr.ac.cau.hamstermind.net

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kr.ac.cau.hamstermind.net.dto.CollectionDto
import kr.ac.cau.hamstermind.net.dto.HamsterDto
import kr.ac.cau.hamstermind.net.dto.HamsterListDto
import kr.ac.cau.hamstermind.net.dto.MeDto
import kr.ac.cau.hamstermind.net.dto.PackOpeningDto
import kr.ac.cau.hamstermind.net.dto.PatchMeRequest
import kr.ac.cau.hamstermind.net.dto.PatchMeRequest.TitleUpdate
import kr.ac.cau.hamstermind.net.dto.PublicProfileDto
import kr.ac.cau.hamstermind.net.dto.Rarity
import kr.ac.cau.hamstermind.net.dto.RegisterRequest
import kr.ac.cau.hamstermind.net.dto.ShowcasePutRequest
import kr.ac.cau.hamstermind.net.dto.ShowcaseSlotInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every DTO against the `example` of the OpenAPI spec (api/src/routes/,
 * api/src/schemas/). The response DTOs have no defaults, so a wrong
 * @SerialName fails here instead of yielding an always-empty field.
 */
class DtoParsingTest {

    private val json = Network.json

    private val hamster = """
        {
          "id": "0f1d2c3b-4a59-4687-9c2d-1e0f8a7b6c5d",
          "name": "Hamster IG d0baa5",
          "description": "commission for a friend <3",
          "artist": "@almarts27",
          "image_url": "https://example.com/placeholder.jpg",
          "source_url": "https://www.instagram.com/p/C0j4nQ-rx4e/",
          "rarity": "ultra-rare",
          "likes": 1843,
          "tags": ["art", "commission"]
        }
    """.trimIndent()

    private fun me(showcaseTitle: String) = """
        {
          "id": "7c9e6679-7425-40de-944b-e07fc1f90ae7",
          "pseudo": "gauthier",
          "email": "a@b.com",
          "pack_credit": 3,
          "next_pack_in_seconds": 412,
          "showcase_title": $showcaseTitle,
          "completion": {
            "owned": 120, "total": 280, "percent": 42.9,
            "by_rarity": {
              "common": { "owned": 78, "total": 145 },
              "rare": { "owned": 30, "total": 86 },
              "ultra-rare": { "owned": 10, "total": 39 },
              "legendary": { "owned": 2, "total": 10 }
            }
          }
        }
    """.trimIndent()

    @Test
    fun `me example parses with all four rarities`() {
        val me = json.decodeFromString<MeDto>(me("\"My legendaries\""))

        assertEquals(3, me.packCredit)
        assertEquals(412, me.nextPackInSeconds)
        assertEquals("My legendaries", me.showcaseTitle)
        val byRarity = me.completion.byRarity
        assertEquals(78, byRarity.common.owned)
        assertEquals(86, byRarity.rare.total)
        assertEquals(10, byRarity.ultraRare.owned)
        assertEquals(10, byRarity.legendary.total)
        assertEquals(42.9, me.completion.percent, 0.0)
    }

    @Test
    fun `a null showcase_title does not fail the parse`() {
        assertNull(json.decodeFromString<MeDto>(me("null")).showcaseTitle)
    }

    @Test
    fun `hamster with null likes and a hyphenated rarity`() {
        val list = json.decodeFromString<HamsterListDto>(
            """{ "items": [${hamster.replace("1843", "null")}], "page": 1, "page_size": 50, "total": 280 }""",
        )
        val card = list.items.single()
        assertNull(card.likes)
        assertEquals(Rarity.ULTRA_RARE, card.rarity)
        assertEquals("https://example.com/placeholder.jpg", card.imageUrl)
        assertEquals("https://www.instagram.com/p/C0j4nQ-rx4e/", card.sourceUrl)
        assertEquals(50, list.pageSize)
    }

    /**
     * `source` is NOT NULL in the schema and `source_url` is required by the
     * contract, so this never happens today. It is here because the failure it
     * would cause is out of proportion to the field: a non-null Kotlin type
     * makes the whole card unparseable, which takes down the card sheet, the
     * booster reveal and the showcase over a link. The screen hides the action
     * instead — see `postLink`.
     */
    @Test
    fun `a card whose source_url is null still parses`() {
        val card = json.decodeFromString<HamsterDto>(
            hamster.replace(""""https://www.instagram.com/p/C0j4nQ-rx4e/"""", "null"),
        )
        assertNull(card.sourceUrl)
        assertEquals("Hamster IG d0baa5", card.name)
        assertEquals("@almarts27", card.artist)
    }

    @Test
    fun `collection example`() {
        val c = json.decodeFromString<CollectionDto>(
            """{ "items": [{ "hamster": $hamster, "amount": 7, "first_obtained_at": "2026-11-26T08:00:00Z" }],
                 "total_owned": 120, "total_cards": 280 }""",
        )
        assertEquals(7, c.items.single().amount)
        assertEquals("2026-11-26T08:00:00Z", c.items.single().firstObtainedAt)
        assertEquals(120, c.totalOwned)
        assertEquals(280, c.totalCards)
    }

    @Test
    fun `pack opening example`() {
        val cards = listOf(true, false, true, false, true)
            .joinToString(",") { """{ "hamster": $hamster, "was_new": $it }""" }
        val p = json.decodeFromString<PackOpeningDto>(
            """{ "pack_opening_id": "b2c3d4e5-f6a7-4b89-9c0d-1e2f3a4b5c6d",
                 "opened_at": "2026-11-26T08:00:00Z", "cards": [$cards],
                 "pack_credit_left": 2, "next_pack_in_seconds": 412 }""",
        )
        assertEquals(5, p.cards.size)
        assertEquals(3, p.cards.count { it.wasNew })
        assertEquals(2, p.packCreditLeft)
        assertEquals(412, p.nextPackInSeconds)
    }

    @Test
    fun `public profile example, with a null showcase title`() {
        val p = json.decodeFromString<PublicProfileDto>(
            """{ "pseudo": "gauthier", "created_at": "2026-11-01T12:00:00Z", "completion_percent": 41.7,
                 "showcase": { "title": null, "slots": [{ "position": 1, "hamster": $hamster }], "score": 143 } }""",
        )
        assertEquals(41.7, p.completionPercent, 0.0)
        assertNull(p.showcase.title)
        assertEquals(1, p.showcase.slots.single().position)
        assertEquals(143, p.showcase.score)
    }

    @Test
    fun `a field the server adds later is ignored`() {
        val withExtra = me("null").replaceFirst("{", """{ "added_in_v2": true,""")
        assertEquals("gauthier", json.decodeFromString<MeDto>(withExtra).pseudo)
    }

    // --- request bodies ---------------------------------------------------

    private inline fun <reified T> encode(value: T): JsonObject =
        Json.parseToJsonElement(json.encodeToString(value)).jsonObject

    @Test
    fun `register body uses the spec's keys`() {
        val body = encode(RegisterRequest("a@b.com", "gauthier", "correct horse"))
        assertEquals(setOf("email", "pseudo", "password"), body.keys)
    }

    @Test
    fun `patch me leaves unset fields out entirely`() {
        val body = encode(PatchMeRequest(pseudo = "gauthier2"))
        assertEquals(setOf("pseudo"), body.keys)
    }

    @Test
    fun `patch me distinguishes setting and clearing the showcase title`() {
        val set = encode(PatchMeRequest(showcaseTitle = TitleUpdate.Set("Mine")))
        assertEquals("Mine", set["showcase_title"]!!.jsonPrimitive.content)

        val cleared = encode(PatchMeRequest(showcaseTitle = TitleUpdate.Clear))
        assertEquals(JsonNull, cleared["showcase_title"])
    }

    @Test
    fun `patch me password change uses snake_case keys`() {
        val body = encode(PatchMeRequest(currentPassword = "old", newPassword = "new-password"))
        assertEquals(setOf("current_password", "new_password"), body.keys)
    }

    @Test
    fun `showcase put sends a null title instead of leaving the key out`() {
        val body = encode(ShowcasePutRequest(title = null, slots = listOf(ShowcaseSlotInput(1, "abc"))))
        assertTrue("title" in body)
        assertEquals(JsonNull, body["title"])
        val slot = Json.parseToJsonElement(body["slots"].toString()).toString()
        assertTrue(slot.contains("\"hamster_id\""))
        assertFalse(slot.contains("hamsterId"))
    }
}
