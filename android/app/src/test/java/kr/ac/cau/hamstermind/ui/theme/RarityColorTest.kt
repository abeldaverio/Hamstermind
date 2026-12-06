package kr.ac.cau.hamstermind.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kr.ac.cau.hamstermind.booster.rarityStyle
import kr.ac.cau.hamstermind.net.dto.Rarity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rarity colours are product data (#63): the hierarchy of the game is
 * read from them on every screen and on every presentation screenshot.
 */
class RarityColorTest {

    private fun contrast(a: Color, b: Color): Double {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05) / (lo + 0.05)
    }

    /** The reveal's frame and glow come from the same accessor as the inventory and showcase. */
    @Test
    fun theBoosterRevealUsesTheThemeColour() {
        Rarity.entries.forEach { assertEquals(it.name, rarityColor(it), rarityStyle(it).color) }
    }

    /** The badge's text stays readable on all four (WCAG AA, normal text). */
    @Test
    fun badgeTextHasAtLeastAAContrast() {
        Rarity.entries.forEach { rarity ->
            val ratio = contrast(rarityColor(rarity), onRarityColor(rarity))
            assertTrue("$rarity badge contrast is $ratio", ratio >= 4.5)
        }
    }

    /**
     * Distinguishable without the label: four different colours, and the pair
     * that matters most — ultra-rare against legendary, the top of the
     * hierarchy — far apart in lightness too, not only in hue.
     */
    @Test
    fun theFourTiersAreDistinct() {
        assertEquals(4, Rarity.entries.map { rarityColor(it) }.toSet().size)
        val top = contrast(rarityColor(Rarity.ULTRA_RARE), rarityColor(Rarity.LEGENDARY))
        assertTrue("ultra-rare vs legendary: $top", top >= 2.5)
    }
}
