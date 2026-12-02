package kr.ac.cau.hamstermind.booster

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kr.ac.cau.hamstermind.R
import kr.ac.cau.hamstermind.net.dto.PackOpeningDto

object ResultTags {
    const val DONE = "result_done"
    const val NEW_COUNT = "result_new_count"
}

/**
 * The 5 cards at once, after the reveal or a Skip, with what is left: the
 * credit and countdown come from the opening's response (through the
 * ViewModel's state), so no network call is made here.
 */
@Composable
fun PackResultScreen(
    pack: PackOpeningDto,
    secondsLeft: Long?,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 150.dp),
        contentPadding = PaddingValues(24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Text(stringResource(R.string.booster_opened_title), style = MaterialTheme.typography.headlineSmall)
                // Counted from the response, never from the local collection.
                Text(
                    stringResource(R.string.result_new_count, pack.cards.count { it.wasNew }, pack.cards.size),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag(ResultTags.NEW_COUNT),
                )
            }
        }
        items(pack.cards) { card -> HamsterCard(card.hamster, compact = true, badge = card.badge()) }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (pack.packCreditLeft == 0) {
                        stringResource(R.string.booster_none)
                    } else {
                        pluralStringResource(R.plurals.booster_left, pack.packCreditLeft, pack.packCreditLeft)
                    },
                    style = MaterialTheme.typography.titleMedium,
                )
                if (secondsLeft != null && pack.packCreditLeft < PACK_CREDIT_CAP) {
                    Text(
                        stringResource(R.string.booster_next_in, formatCountdown(secondsLeft)),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Button(onClick = onDone, modifier = Modifier.fillMaxWidth().testTag(ResultTags.DONE)) {
                    Text(stringResource(R.string.booster_done))
                }
            }
        }
    }
}
