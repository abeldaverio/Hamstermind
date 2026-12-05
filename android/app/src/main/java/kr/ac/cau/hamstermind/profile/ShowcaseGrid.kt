package kr.ac.cau.hamstermind.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kr.ac.cau.hamstermind.R
import kr.ac.cau.hamstermind.booster.cardImageRequest
import kr.ac.cau.hamstermind.booster.rarityStyle
import kr.ac.cau.hamstermind.net.dto.HamsterDto
import kr.ac.cau.hamstermind.net.dto.ShowcaseSlotDto

object ShowcaseGridTags {
    fun slot(position: Int) = "showcase_slot_$position"

    fun clear(position: Int) = "showcase_clear_$position"
}

/**
 * The 3x3 grid, shared by the profile (#55), the editor (#56) and another
 * player's showcase (#57) — the ticket asks for exactly one of these, and
 * three near-copies is how the "card at position 5 shows up top-left" bug gets
 * fixed in two places out of three.
 *
 * ## Positional, not sequential
 *
 * [slots] is a map keyed by **position**, 1..9. `GET /users/{pseudo}` returns
 * a sparse list, and walking that list in order puts a lone card at position 5
 * in the top-left cell. [showcaseSlotsByPosition] is the one conversion.
 *
 * ## Why three Rows and not a LazyVerticalGrid
 *
 * The profile scrolls, and a lazy grid inside a scrolling column fails with an
 * infinite height constraint. Nine cells are known in advance and all on
 * screen, so there is nothing to be lazy about.
 *
 * [onClear] is what tells the editor from the two read-only uses: null means
 * the cells cannot be emptied, and no remove button is drawn.
 */
@Composable
fun ShowcaseGrid(
    slots: Map<Int, HamsterDto>,
    onSlotClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onClear: ((Int) -> Unit)? = null,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in 0 until 3) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                for (column in 1..3) {
                    val position = row * 3 + column
                    ShowcaseCell(
                        position = position,
                        hamster = slots[position],
                        onClick = { onSlotClick(position) },
                        onClear = onClear?.let { clear -> { clear(position) } },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** The API's sparse list, indexed the only way the grid can use it. */
fun showcaseSlotsByPosition(slots: List<ShowcaseSlotDto>): Map<Int, HamsterDto> =
    slots.associate { it.position to it.hamster }

@Composable
private fun ShowcaseCell(
    position: Int,
    hamster: HamsterDto?,
    onClick: () -> Unit,
    onClear: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val visual = hamster?.let { rarityStyle(it.rarity) }

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(12.dp))
            .border(
                BorderStroke(
                    visual?.borderWidth ?: 1.dp,
                    visual?.color ?: MaterialTheme.colorScheme.outlineVariant,
                ),
                RoundedCornerShape(12.dp),
            )
            .clickable(onClick = onClick)
            .testTag(ShowcaseGridTags.slot(position))
            .semantics(mergeDescendants = true) {},
    ) {
        if (hamster == null) {
            // An empty cell is drawn, not skipped: the hole is the information
            // — it says which of the nine is still to fill.
            Text(
                text = stringResource(R.string.showcase_empty_slot),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center),
            )
        } else {
            AsyncImage(
                model = cardImageRequest(LocalContext.current, hamster.imageUrl),
                contentDescription = hamster.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            onClear?.let { clear ->
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .clickable(onClick = clear)
                        .testTag(ShowcaseGridTags.clear(position)),
                ) {
                    Text(
                        text = stringResource(R.string.showcase_remove),
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
            }
        }
    }
}
