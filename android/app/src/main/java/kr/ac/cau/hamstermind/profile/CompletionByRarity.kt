package kr.ac.cau.hamstermind.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kr.ac.cau.hamstermind.R
import kr.ac.cau.hamstermind.booster.rarityStyle
import kr.ac.cau.hamstermind.net.dto.ByRarityDto
import kr.ac.cau.hamstermind.net.dto.Rarity
import kr.ac.cau.hamstermind.net.dto.progressOf
import androidx.compose.foundation.layout.Box
import kr.ac.cau.hamstermind.ui.theme.RarityBadge

object CompletionByRarityTags {
    const val LIST = "profile_by_rarity"

    fun row(rarity: Rarity) = "profile_by_rarity_${rarity.name}"
}

/**
 * The four rarities as named rows, one per line.
 *
 * ## Why this is not the inventory's header
 *
 * The inventory shows the same four figures as a tight strip of unlabelled
 * bars, because it sits above the tabs and competes with the grid for height.
 * Here the breakdown *is* the content, so each row gets its name and its
 * counter spelled out. The two share what must not drift — the colours
 * ([rarityStyle]), the names (`R.string`) and the enum-to-field mapping
 * ([progressOf]) — and differ only in layout, which is the part that is
 * supposed to differ.
 *
 * All four rows are always drawn, including a rarity at zero: "legendary
 * 0 / 10" is the reason a player opens this screen.
 */
@Composable
fun CompletionByRarity(byRarity: ByRarityDto, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().testTag(CompletionByRarityTags.LIST),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Rarity.entries.forEach { rarity -> RarityRow(rarity, byRarity) }
    }
}

@Composable
private fun RarityRow(rarity: Rarity, byRarity: ByRarityDto) {
    val visual = rarityStyle(rarity)
    val progress = byRarity.progressOf(rarity)

    // Merged: "legendary 2 / 10" is one reading, and a tag on this Row would
    // otherwise expose no text at all to a screen reader or to a test.
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(CompletionByRarityTags.row(rarity))
            .semantics(mergeDescendants = true) {},
    ) {
        // The shared badge, not the label in the rarity's colour: that is
        // unreadable for common and legendary on a light background.
        Box(Modifier.width(88.dp)) { RarityBadge(rarity, compact = true) }
        LinearProgressIndicator(
            progress = {
                // Clamped: a total of zero can only come from a server that
                // has lost its catalogue, and a division by it must not paint
                // a NaN-wide bar.
                if (progress.total == 0) 0f
                else (progress.owned.toFloat() / progress.total).coerceIn(0f, 1f)
            },
            color = visual.color,
            modifier = Modifier.weight(1f).height(6.dp),
        )
        Text(
            text = stringResource(R.string.inventory_rarity_progress, progress.owned, progress.total),
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.End,
            modifier = Modifier.width(64.dp),
        )
    }
}
