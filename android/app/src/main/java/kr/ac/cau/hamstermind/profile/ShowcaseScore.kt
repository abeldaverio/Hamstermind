package kr.ac.cau.hamstermind.profile

import kr.ac.cau.hamstermind.net.dto.HamsterDto
import kr.ac.cau.hamstermind.net.dto.Rarity

/** The 3x3 grid of the frozen contract. Positions are 1..9, never 0-based. */
const val SHOWCASE_SLOTS = 9

/** `user.showcase_title` is `z.string().max(128)`; the field stops there so the 422 cannot happen. */
const val SHOWCASE_TITLE_MAX = 128

/**
 * The curation weights, **mirrored** from `api/src/showcase/score.ts`.
 *
 * Duplicating them is a deliberate, narrow exception to "the formula lives in
 * one place". The ticket asks the editor to show the score the save *would*
 * produce, before the save; the only alternative is a round trip per tap, on a
 * screen whose whole design is "nothing leaves the device until Save".
 *
 * What keeps the copy honest is that the server's answer is authoritative: the
 * `PUT` returns its own `score`, the ViewModel adopts it, and
 * `ShowcaseScoreTest` pins these four numbers against the values read from
 * `score.ts`. If the two ever drift, the projected score and the saved score
 * disagree on screen, which is visible rather than silent.
 *
 * A `when` rather than a map: a rarity added to the enum fails to compile here
 * instead of throwing at runtime on someone's phone.
 */
fun weightOf(rarity: Rarity): Int = when (rarity) {
    Rarity.COMMON -> 1
    Rarity.RARE -> 3
    Rarity.ULTRA_RARE -> 10
    Rarity.LEGENDARY -> 30
}

/** Nine legendaries. Nothing scores higher, which is what makes 270 mean something. */
const val SHOWCASE_SCORE_MAX = SHOWCASE_SLOTS * 30

/**
 * The sum over the cards actually on display.
 *
 * Empty slots do not take part: an empty showcase scores 0 because the sum of
 * nothing is 0, not because nine nulls were each counted as zero.
 */
fun computeShowcaseScore(cards: Collection<HamsterDto>): Int = cards.sumOf { weightOf(it.rarity) }
