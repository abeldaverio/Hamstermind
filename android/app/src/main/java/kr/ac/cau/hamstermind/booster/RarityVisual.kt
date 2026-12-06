package kr.ac.cau.hamstermind.booster

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kr.ac.cau.hamstermind.net.dto.Rarity
import kr.ac.cau.hamstermind.ui.theme.rarityColor
import kr.ac.cau.hamstermind.ui.theme.rarityLabel

/**
 * How a rarity looks, everywhere a card is shown: the reveal here, and the
 * inventory and showcase screens (6.x, 7.x) — call [rarityStyle] rather than
 * picking colours again, so a "legendary" looks the same on every screen.
 *
 * The colour comes from `ui/theme/Rarity.kt` ([rarityColor]), the single
 * source of rarity colours: this file decides how much of it is shown, never
 * which colour it is. Each step up adds something the previous one does not have, so the
 * four are distinct even in a greyscale screenshot: border width, glow,
 * then a full-screen effect.
 */
data class RarityVisual(
    /** Border, glow and accent colour. */
    val color: Color,
    val borderWidth: Dp,
    /** A halo around the card. Off for common, the understated one. */
    val glow: Boolean,
    /** The whole reveal screen lights up. Legendary only. */
    val fullScreen: Boolean,
    /** Build-up before the card turns over; 0 = none. */
    val suspenseMillis: Int,
    /** The flip itself. */
    val flipMillis: Int,
    /** How long the card stays before the reveal moves on by itself. */
    val dwellMillis: Long,
    @StringRes val label: Int,
)

fun rarityStyle(rarity: Rarity): RarityVisual = when (rarity) {
    Rarity.COMMON -> RarityVisual(
        color = rarityColor(rarity),
        label = rarityLabel(rarity),
        borderWidth = 1.dp,
        glow = false,
        fullScreen = false,
        suspenseMillis = 0,
        flipMillis = 350,
        dwellMillis = 1_500,
    )
    Rarity.RARE -> RarityVisual(
        color = rarityColor(rarity),
        label = rarityLabel(rarity),
        borderWidth = 3.dp,
        glow = false,
        fullScreen = false,
        suspenseMillis = 0,
        flipMillis = 500,
        dwellMillis = 1_800,
    )
    Rarity.ULTRA_RARE -> RarityVisual(
        color = rarityColor(rarity),
        label = rarityLabel(rarity),
        borderWidth = 4.dp,
        glow = true,
        fullScreen = false,
        suspenseMillis = 500,
        flipMillis = 800,
        dwellMillis = 2_500,
    )
    Rarity.LEGENDARY -> RarityVisual(
        color = rarityColor(rarity),
        label = rarityLabel(rarity),
        borderWidth = 5.dp,
        glow = true,
        fullScreen = true,
        suspenseMillis = 1_400,
        flipMillis = 1_000,
        dwellMillis = 3_500,
    )
}
