package kr.ac.cau.hamstermind.ui.theme

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kr.ac.cau.hamstermind.R
import kr.ac.cau.hamstermind.net.dto.Rarity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape

/**
 * The colour of a rarity: the ONE accessor every screen goes through — the
 * inventory, the card sheet, the booster reveal, the showcase, the completion
 * bars. `booster/RarityVisual.kt` builds its frame and glow from it too.
 *
 * Not `@Composable` and not read from the colour scheme on purpose: the value
 * is the same in light and dark mode (see Color.kt), and non-composable code
 * such as `rarityStyle()` must be able to ask for it.
 */
fun rarityColor(rarity: Rarity): Color = when (rarity) {
    Rarity.COMMON -> RarityCommon
    Rarity.RARE -> RarityRare
    Rarity.ULTRA_RARE -> RarityUltraRare
    Rarity.LEGENDARY -> RarityLegendary
}

/** Text and icons drawn ON [rarityColor]. Checked for contrast in Color.kt. */
fun onRarityColor(rarity: Rarity): Color = when (rarity) {
    Rarity.COMMON -> OnRarityCommon
    Rarity.RARE -> OnRarityRare
    Rarity.ULTRA_RARE -> OnRarityUltraRare
    Rarity.LEGENDARY -> OnRarityLegendary
}

/** The rarity's display name. */
@StringRes
fun rarityLabel(rarity: Rarity): Int = when (rarity) {
    Rarity.COMMON -> R.string.rarity_common
    Rarity.RARE -> R.string.rarity_rare
    Rarity.ULTRA_RARE -> R.string.rarity_ultra_rare
    Rarity.LEGENDARY -> R.string.rarity_legendary
}

/**
 * A rarity, as a filled pill: [onRarityColor] text on [rarityColor].
 *
 * Always a badge, never the rarity's colour used as text colour: gold or grey
 * text on the cream background is under 2.5:1 and unreadable, whereas every
 * on-colour/colour pair here is at least 4.5:1.
 *
 * One node with the label as its text, so a test can tag it and read it.
 */
@Composable
fun RarityBadge(rarity: Rarity, modifier: Modifier = Modifier, compact: Boolean = false) {
    Text(
        text = stringResource(rarityLabel(rarity)),
        style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = onRarityColor(rarity),
        maxLines = 1,
        modifier = modifier
            .background(rarityColor(rarity), RoundedCornerShape(50))
            .padding(horizontal = if (compact) 8.dp else 12.dp, vertical = if (compact) 2.dp else 4.dp),
    )
}

/** A swatch of the rarity's colour, in front of its name on a filter chip. */
@Composable
fun RarityDot(rarity: Rarity, modifier: Modifier = Modifier) {
    Box(modifier.size(10.dp).background(rarityColor(rarity), CircleShape))
}

/** The NEW badge's colours, for the booster reveal. */
val newBadgeColor: Color get() = NewBadge
val onNewBadgeColor: Color get() = OnNewBadge
