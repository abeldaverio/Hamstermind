package kr.ac.cau.hamstermind.inventory

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.util.Locale
import kr.ac.cau.hamstermind.R
import kr.ac.cau.hamstermind.booster.rarityStyle
import kr.ac.cau.hamstermind.net.dto.CompletionDto
import kr.ac.cau.hamstermind.net.dto.RarityProgressDto
import kr.ac.cau.hamstermind.net.dto.Rarity

object CompletionTags {
    const val HEADER = "inventory_completion"
    const val OVERALL = "inventory_completion_overall"
    const val COPIES = "inventory_completion_copies"
    const val BAR = "inventory_completion_bar"

    fun rarityRow(rarity: Rarity) = "inventory_completion_${rarity.name}"
}

/**
 * How far the collection has come, above the tabs because it describes the
 * whole inventory rather than either pane.
 *
 * ## The two numbers that look like a contradiction
 *
 * "47 / 280" counts **distinct cards**; a player holding seven copies of one
 * card has moved one step, not seven. The copies are shown next to it and
 * labelled, because the alternative is a player seeing their collection sit
 * at 47 after twenty boosters and assuming the app lost their cards. Adding
 * the amounts into the completion figure instead is what produces the
 * infamous "612 / 280".
 *
 * Nothing here is computed from the loaded items: [CompletionDto] is the
 * database's own count, and the catalogue grid only ever holds a page of it.
 */
@Composable
fun CompletionHeader(progress: Progress, modifier: Modifier = Modifier) {
    val completion = progress.completion ?: return

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .testTag(CompletionTags.HEADER),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = stringResource(
                R.string.inventory_completion,
                completion.owned,
                completion.total,
                // The server already rounded to one decimal; this only writes
                // it with one, so 17.0 does not print as "17".
                String.format(Locale.ROOT, "%.1f", completion.percent),
            ),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.testTag(CompletionTags.OVERALL),
        )

        LinearProgressIndicator(
            // A player with hundreds of duplicates must not see a bar run off
            // the end: the fraction is built from distinct cards, and clamped
            // anyway in case the two figures ever disagree.
            progress = { if (completion.total == 0) 0f else (completion.owned.toFloat() / completion.total).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(8.dp).testTag(CompletionTags.BAR),
        )

        Text(
            text = stringResource(
                R.string.inventory_distinct_and_copies,
                completion.owned,
                progress.totalCopies,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag(CompletionTags.COPIES),
        )

        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // All four, always, including a rarity at zero: "legendary 0 / 10"
            // is the whole point of a breakdown.
            Rarity.entries.forEach { rarity ->
                RarityProgress(
                    rarity = rarity,
                    progress = completion.byRarity.of(rarity),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun RarityProgress(rarity: Rarity, progress: RarityProgressDto, modifier: Modifier = Modifier) {
    val visual = rarityStyle(rarity)

    // Merged for the same reason as the pills: "legendary 0 / 10" is one
    // reading, and the label is a child of the tagged column.
    Column(
        modifier = modifier
            .testTag(CompletionTags.rarityRow(rarity))
            .semantics(mergeDescendants = true) {},
    ) {
        LinearProgressIndicator(
            progress = { if (progress.total == 0) 0f else (progress.owned.toFloat() / progress.total).coerceIn(0f, 1f) },
            color = visual.color,
            modifier = Modifier.fillMaxWidth().height(4.dp),
        )
        Text(
            text = stringResource(R.string.inventory_rarity_progress, progress.owned, progress.total),
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
        )
    }
}

/**
 * The DTO names the four rarities as fields because the contract does; this
 * is the one place that turns an enum back into the matching one, so no call
 * site has to spell `ultra-rare` and get it wrong.
 */
private fun kr.ac.cau.hamstermind.net.dto.ByRarityDto.of(rarity: Rarity): RarityProgressDto = when (rarity) {
    Rarity.COMMON -> common
    Rarity.RARE -> rare
    Rarity.ULTRA_RARE -> ultraRare
    Rarity.LEGENDARY -> legendary
}
