package kr.ac.cau.hamstermind.profile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kr.ac.cau.hamstermind.R
import kr.ac.cau.hamstermind.booster.HamsterCard
import kr.ac.cau.hamstermind.booster.rarityStyle
import kr.ac.cau.hamstermind.net.dto.HamsterDto
import kr.ac.cau.hamstermind.net.dto.Rarity
import kr.ac.cau.hamstermind.ui.theme.RarityDot

object PickerTags {
    const val DIALOG = "picker_dialog"
    const val SEARCH = "picker_search"
    const val CLOSE = "picker_close"
    const val EMPTY = "picker_empty"
    const val COUNT = "picker_count"

    fun card(hamsterId: String) = "picker_card_$hamsterId"

    /** The "already on slot N" note on a card that is placed. */
    fun placed(hamsterId: String) = "picker_placed_$hamsterId"

    fun rarityChip(rarity: Rarity) = "picker_chip_${rarity.name}"
}

/**
 * Picks one of the player's own cards for a position.
 *
 * ## Why a dialog and not a bottom sheet
 *
 * The ticket offers a bottom sheet. `ModalBottomSheet` is still behind
 * `@ExperimentalMaterial3Api`, and no screen in this app opts into
 * experimental Material 3 (the same reason there is no Scaffold anywhere).
 * A full-height [Dialog] is stable API and suits the content better: this is
 * a searchable grid over up to 280 owned cards, which a half-height sheet
 * would show four of.
 *
 * ## Why only owned cards
 *
 * `PUT /me/showcase` answers 422 `CARD_NOT_OWNED` for anything else. Offering
 * only what `GET /me/collection` returned means that error cannot be reached
 * through the interface at all, rather than being reported after the fact.
 */
@Composable
fun CardPickerDialog(
    state: ShowcaseEditorUiState,
    onDismiss: () -> Unit,
    onQuery: (String) -> Unit,
    onRarity: (Rarity?) -> Unit,
    onPick: (HamsterDto) -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(modifier = Modifier.fillMaxSize().testTag(PickerTags.DIALOG)) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 8.dp, end = 16.dp, top = 12.dp),
                ) {
                    TextButton(onClick = onDismiss, modifier = Modifier.testTag(PickerTags.CLOSE)) {
                        Text(stringResource(R.string.action_cancel))
                    }
                    Text(
                        text = stringResource(R.string.picker_title, state.picking ?: 0),
                        style = MaterialTheme.typography.titleLarge,
                    )
                }

                OutlinedTextField(
                    value = state.pickerFilters.query,
                    onValueChange = onQuery,
                    label = { Text(stringResource(R.string.picker_search)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag(PickerTags.SEARCH),
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                ) {
                    Rarity.entries.forEach { rarity ->
                        FilterChip(
                            selected = state.pickerFilters.rarity == rarity,
                            onClick = { onRarity(rarity) },
                            label = { Text(stringResource(rarityStyle(rarity).label)) },
                            leadingIcon = { RarityDot(rarity) },
                            modifier = Modifier.testTag(PickerTags.rarityChip(rarity)),
                        )
                    }
                }

                val cards = state.pickable
                Text(
                    text = stringResource(R.string.picker_count, cards.size),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).testTag(PickerTags.COUNT),
                )

                if (cards.isEmpty()) {
                    Box(Modifier.fillMaxSize(), Alignment.Center) {
                        Text(
                            text = stringResource(
                                if (state.owned.isEmpty()) R.string.picker_nothing_owned else R.string.picker_no_match,
                            ),
                            modifier = Modifier.testTag(PickerTags.EMPTY),
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(140.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(cards, key = { it.id }) { card ->
                            PickerCell(
                                hamster = card,
                                placedAt = state.positionOf(card.id),
                                onPick = { onPick(card) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerCell(hamster: HamsterDto, placedAt: Int?, onPick: () -> Unit) {
    Box {
        HamsterCard(
            hamster = hamster,
            compact = true,
            modifier = Modifier.clickable(onClick = onPick),
        )
        // Said before the tap, not after: picking a placed card MOVES it, and
        // the player should know which cell is about to empty.
        placedAt?.let { position ->
            Surface(
                shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .testTag(PickerTags.placed(hamster.id))
                    .semantics(mergeDescendants = true) {},
            ) {
                Text(
                    text = stringResource(R.string.picker_placed, position),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
    }
}
