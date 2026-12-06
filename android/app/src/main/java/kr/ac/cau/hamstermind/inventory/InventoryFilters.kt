package kr.ac.cau.hamstermind.inventory

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kr.ac.cau.hamstermind.R
import kr.ac.cau.hamstermind.booster.rarityStyle
import kr.ac.cau.hamstermind.net.dto.CollectionSort
import kr.ac.cau.hamstermind.net.dto.Rarity
import kr.ac.cau.hamstermind.ui.theme.RarityDot

object FilterTags {
    const val BAR = "inventory_filter_bar"
    const val COUNT = "inventory_result_count"
    const val SORT = "inventory_sort"
    const val RESET = "inventory_reset_filters"

    fun rarityChip(rarity: Rarity) = "inventory_chip_${rarity.name}"

    fun sortOption(sort: CollectionSort) = "inventory_sort_${sort.name}"
}

/**
 * The bar above the grid: one rarity at a time, and — on My collection only —
 * the sort order.
 *
 * ## Why chips rather than a dropdown for the rarity
 *
 * There are exactly four rarities and they never change, so the whole choice
 * fits on screen and the current one is visible without opening anything.
 * That matters because the result count underneath only makes sense next to
 * the filter that produced it.
 *
 * ## Why a menu rather than a SegmentedButton for the sort
 *
 * The ticket offers either. `SingleChoiceSegmentedButtonRow` is still behind
 * `@ExperimentalMaterial3Api`, and this app's screens deliberately stay off
 * experimental Material 3 (the same reason there is no Scaffold or TopAppBar
 * anywhere). A `TextButton` plus a `DropdownMenu` is stable API, and it also
 * leaves room for the three labels, which do not fit as segments at 360 dp.
 */
@Composable
fun InventoryFilterBar(
    filters: InventoryFilters,
    resultCount: Int?,
    showSort: Boolean,
    onSelectRarity: (Rarity) -> Unit,
    onSelectSort: (CollectionSort) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth().testTag(FilterTags.BAR)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            // Four labels do not fit across a 360 dp phone. Scrolling beats
            // wrapping to a second line, which would move the grid down by a
            // row for everyone whose screen is narrow.
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Rarity.entries.forEach { rarity ->
                val style = rarityStyle(rarity)
                FilterChip(
                    selected = filters.rarity == rarity,
                    // Tapping the chip that is already on clears the filter;
                    // the ViewModel does that, so the chip stays a plain
                    // "this one was tapped".
                    onClick = { onSelectRarity(rarity) },
                    label = { Text(stringResource(style.label)) },
                    leadingIcon = { RarityDot(rarity) },
                    modifier = Modifier.testTag(FilterTags.rarityChip(rarity)),
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
        ) {
            Text(
                // Null while the first answer is still out: showing "0 cards"
                // there would be a count of something nobody has counted.
                text = resultCount?.let { stringResource(R.string.inventory_result_count, it) }.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag(FilterTags.COUNT),
            )
            if (showSort) SortMenu(current = filters.sort, onSelect = onSelectSort)
        }
    }
}

@Composable
private fun SortMenu(current: CollectionSort, onSelect: (CollectionSort) -> Unit) {
    var open by remember { mutableStateOf(false) }

    Box {
        TextButton(onClick = { open = true }, modifier = Modifier.testTag(FilterTags.SORT)) {
            Text(stringResource(R.string.inventory_sort_label, stringResource(current.label)))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            CollectionSort.entries.forEach { sort ->
                DropdownMenuItem(
                    text = { Text(stringResource(sort.label)) },
                    onClick = {
                        open = false
                        onSelect(sort)
                    },
                    modifier = Modifier.testTag(FilterTags.sortOption(sort)),
                )
            }
        }
    }
}

private val CollectionSort.label: Int
    get() = when (this) {
        CollectionSort.NAME -> R.string.inventory_sort_name
        CollectionSort.RARITY -> R.string.inventory_sort_rarity
        CollectionSort.OBTAINED -> R.string.inventory_sort_obtained
    }
