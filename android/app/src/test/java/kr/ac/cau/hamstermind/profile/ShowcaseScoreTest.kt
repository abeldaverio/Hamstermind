package kr.ac.cau.hamstermind.profile

import java.io.File
import kr.ac.cau.hamstermind.net.dto.HamsterDto
import kr.ac.cau.hamstermind.net.dto.Rarity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class ShowcaseScoreTest {

    private fun card(rarity: Rarity) = HamsterDto(
        id = "c-${rarity.name}",
        name = "n",
        description = "d",
        artist = "@almarts27",
        imageUrl = "",
        sourceUrl = "",
        rarity = rarity,
        likes = null,
        tags = emptyList(),
    )

    @Test
    fun theFourWeightsAreTheOnesTheContractNames() {
        assertEquals(1, weightOf(Rarity.COMMON))
        assertEquals(3, weightOf(Rarity.RARE))
        assertEquals(10, weightOf(Rarity.ULTRA_RARE))
        assertEquals(30, weightOf(Rarity.LEGENDARY))
    }

    @Test
    fun anEmptyShowcaseScoresZero() {
        assertEquals(0, computeShowcaseScore(emptyList()))
    }

    @Test
    fun nineLegendariesIsTheCeilingAndNothingPassesIt() {
        val best = List(SHOWCASE_SLOTS) { card(Rarity.LEGENDARY) }
        assertEquals(SHOWCASE_SCORE_MAX, computeShowcaseScore(best))
        assertEquals(270, SHOWCASE_SCORE_MAX)
    }

    @Test
    fun aMixedShowcaseSumsItsFilledSlotsOnly() {
        val cards = listOf(card(Rarity.COMMON), card(Rarity.RARE), card(Rarity.LEGENDARY))
        assertEquals(1 + 3 + 30, computeShowcaseScore(cards))
    }

    /**
     * The guard on the deliberate duplication.
     *
     * These four numbers also live in `api/src/showcase/score.ts`, which is
     * the authority. This reads that file and compares, so a change there
     * fails here instead of showing up as a projected score that disagrees
     * with the saved one on a player's screen.
     *
     * Skipped rather than failed when the file is not reachable: the Android
     * module has to stay buildable on its own, and a test that depends on a
     * sibling directory must not be the thing that breaks that.
     */
    @Test
    fun theWeightsStillMatchTheServersTable() {
        val source = generateSequence(File(".").absoluteFile) { it.parentFile }
            .map { File(it, "api/src/showcase/score.ts") }
            .firstOrNull { it.isFile }

        assumeTrue("api/src/showcase/score.ts not reachable from this module", source != null)
        val text = source!!.readText()

        val table = Regex("""RARITY_WEIGHT[^{]*\{([^}]*)}""").find(text)?.groupValues?.get(1)
        assertTrue("RARITY_WEIGHT not found in ${source.path}", table != null)

        val server = Regex("""'?([a-z-]+)'?\s*:\s*(\d+)""")
            .findAll(table!!)
            .associate { it.groupValues[1] to it.groupValues[2].toInt() }

        assertEquals(
            "the Android mirror and api/src/showcase/score.ts have drifted",
            mapOf("common" to 1, "rare" to 3, "ultra-rare" to 10, "legendary" to 30),
            server,
        )
        assertEquals(server.getValue("common"), weightOf(Rarity.COMMON))
        assertEquals(server.getValue("rare"), weightOf(Rarity.RARE))
        assertEquals(server.getValue("ultra-rare"), weightOf(Rarity.ULTRA_RARE))
        assertEquals(server.getValue("legendary"), weightOf(Rarity.LEGENDARY))
    }
}
