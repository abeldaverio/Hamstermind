package kr.ac.cau.hamstermind.inventory

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kr.ac.cau.hamstermind.R
import kr.ac.cau.hamstermind.booster.HamsterCard
import kr.ac.cau.hamstermind.net.dto.CollectionSort
import kr.ac.cau.hamstermind.net.dto.HamsterDto
import kr.ac.cau.hamstermind.net.dto.Rarity
import kr.ac.cau.hamstermind.ui.theme.HamstermindTheme

/**
 * Smallest a cell may be before the grid drops a column. 160 dp gives 2
 * columns on a phone (360–430 dp wide) and 3 from about 540 dp, which is a
 * small tablet or a phone in landscape.
 *
 * [GridCells.Adaptive] rather than a width breakpoint and a column count: the
 * rule the layout actually has is "a card must not get smaller than this", and
 * stating it that way means there is no screen size that was not thought of.
 */
private val CELL_MIN_WIDTH = 160.dp

/**
 * How many cards from the end of the loaded list the grid starts fetching the
 * next page. Roughly four rows at two columns, so the next page is usually
 * there before the player reaches the bottom.
 */
private const val PREFETCH_DISTANCE = 8

object InventoryTags {
    const val TAB_COLLECTION = "inventory_tab_collection"
    const val TAB_CATALOGUE = "inventory_tab_catalogue"
    const val GRID = "inventory_grid"
    const val EMPTY = "inventory_empty"
    const val ERROR = "inventory_error"
    const val LOADING = "inventory_loading"
    const val LOADING_MORE = "inventory_loading_more"
    const val RETRY = "inventory_retry"
    const val GO_TO_BOOSTER = "inventory_go_to_booster"

    /** The "xN" pill. Per card, so a test can name the cell it means. */
    fun count(hamsterId: String) = "inventory_count_$hamsterId"

    /** The "Not owned" pill on a catalogue cell. */
    fun notOwned(hamsterId: String) = "inventory_not_owned_$hamsterId"
}

/**
 * How far a card the player does not own is faded on the Catalogue tab.
 *
 * Low enough that owned and missing cards are told apart at a glance on one
 * screenful, high enough that the artwork is still readable — the catalogue
 * is also how a player decides they want a card.
 */
private const val NOT_OWNED_ALPHA = 0.38f

@Composable
fun InventoryRoute(
    onBack: () -> Unit,
    onGoToBooster: () -> Unit,
    onOpenCard: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: InventoryViewModel = viewModel(factory = InventoryViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    // Every return to the foreground re-reads the collection: five cards may
    // have been added on the booster screen since this one was last seen.
    LifecycleStartEffect(viewModel) {
        viewModel.onStart()
        onStopOrDispose { }
    }

    InventoryScreen(
        state = state,
        onSelectTab = viewModel::selectTab,
        onSelectRarity = viewModel::selectRarity,
        onSelectSort = viewModel::selectSort,
        onResetFilters = viewModel::resetFilters,
        onLoadMore = viewModel::loadMore,
        onRetry = viewModel::retry,
        onBack = onBack,
        onGoToBooster = onGoToBooster,
        onOpenCard = onOpenCard,
        modifier = modifier,
    )
}

@Composable
fun InventoryScreen(
    state: InventoryUiState,
    onSelectTab: (InventoryTab) -> Unit,
    // Required, not defaulted: a caller that forgets one would compile and
    // ship a filter bar whose chips do nothing. It also keeps `modifier` the
    // first optional parameter, which is the Compose convention lint checks.
    onSelectRarity: (Rarity) -> Unit,
    onSelectSort: (CollectionSort) -> Unit,
    onResetFilters: () -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    onGoToBooster: () -> Unit,
    onOpenCard: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Hoisted out of the `when` below, one per tab, so each grid keeps its own
    // scroll position across a tab switch: coming back to the catalogue must
    // not jump to the top of 280 cards.
    val collectionGrid = rememberLazyGridState()
    val catalogueGrid = rememberLazyGridState()

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 8.dp, end = 24.dp, top = 16.dp),
        ) {
            TextButton(onClick = onBack) { Text(stringResource(R.string.action_back)) }
            Text(stringResource(R.string.inventory_title), style = MaterialTheme.typography.headlineSmall)
        }

        // Above the tabs: it describes the whole collection, not either pane.
        CompletionHeader(state.progress, Modifier.padding(top = 8.dp, bottom = 12.dp))

        TabRow(selectedTabIndex = state.tab.ordinal) {
            Tab(
                selected = state.tab == InventoryTab.COLLECTION,
                onClick = { onSelectTab(InventoryTab.COLLECTION) },
                text = { Text(stringResource(R.string.inventory_tab_collection)) },
                modifier = Modifier.testTag(InventoryTags.TAB_COLLECTION),
            )
            Tab(
                selected = state.tab == InventoryTab.CATALOGUE,
                onClick = { onSelectTab(InventoryTab.CATALOGUE) },
                text = { Text(stringResource(R.string.inventory_tab_catalogue)) },
                modifier = Modifier.testTag(InventoryTags.TAB_CATALOGUE),
            )
        }

        InventoryFilterBar(
            filters = state.filters,
            resultCount = state.resultCount,
            // `GET /hamsters` takes no sort: see InventoryFilters' KDoc. This
            // also satisfies the ticket's "Obtained is not offered on the
            // Catalogue tab", since nothing is.
            showSort = state.tab == InventoryTab.COLLECTION,
            onSelectRarity = onSelectRarity,
            onSelectSort = onSelectSort,
        )

        val visibleGrid = when (state.tab) {
            InventoryTab.COLLECTION -> collectionGrid
            InventoryTab.CATALOGUE -> catalogueGrid
        }
        ScrollToTopOnFilterChange(state.filterGeneration, visibleGrid)

        when (state.tab) {
            InventoryTab.COLLECTION -> CollectionPaneContent(
                pane = state.collection,
                gridState = collectionGrid,
                filtered = state.filters.rarity != null,
                onRetry = onRetry,
                onGoToBooster = onGoToBooster,
                onOpenCard = onOpenCard,
                onResetFilters = onResetFilters,
            )
            InventoryTab.CATALOGUE -> CataloguePaneContent(
                pane = state.catalogue,
                gridState = catalogueGrid,
                ownedIds = state.progress.ownedIds,
                filtered = state.filters.rarity != null,
                onLoadMore = onLoadMore,
                onRetry = onRetry,
                onOpenCard = onOpenCard,
                onResetFilters = onResetFilters,
            )
        }
    }
}

@Composable
private fun CollectionPaneContent(
    pane: CollectionPane,
    gridState: LazyGridState,
    filtered: Boolean,
    onRetry: () -> Unit,
    onGoToBooster: () -> Unit,
    onOpenCard: (String) -> Unit,
    onResetFilters: () -> Unit,
) {
    when {
        // The error is checked before the items, but only when there is
        // nothing to show: a refresh that failed over a filled grid leaves the
        // grid alone and reports itself in the footer instead.
        pane.items.isEmpty() && pane.error != null -> FullScreenError(pane.error, onRetry)
        pane.items.isEmpty() && pane.loading -> FullScreenLoading()
        // Two different nothings. "You own no cards" sends the player to a
        // booster; "this filter matched nothing" must not, because the cards
        // are there and a booster would not help.
        pane.isEmpty && filtered -> FilteredEmpty(onResetFilters)
        pane.isEmpty -> EmptyCollection(onGoToBooster)
        else -> CardGrid(gridState) {
            items(pane.items, key = { it.hamster.id }) { item ->
                InventoryCell(
                    hamster = item.hamster,
                    amount = item.amount,
                    owned = true,
                    onOpenCard = onOpenCard,
                )
            }
            // A failed refresh, with the collection still on screen above it.
            pane.error?.let { footerError(it, onRetry) }
        }
    }
}

@Composable
private fun CataloguePaneContent(
    pane: CataloguePane,
    gridState: LazyGridState,
    ownedIds: Set<String>,
    filtered: Boolean,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onOpenCard: (String) -> Unit,
    onResetFilters: () -> Unit,
) {
    LoadMoreWhenNearEnd(
        gridState = gridState,
        itemCount = pane.items.size,
        enabled = pane.canLoadMore,
        onLoadMore = onLoadMore,
    )

    when {
        pane.items.isEmpty() && pane.error != null -> FullScreenError(pane.error, onRetry)
        pane.items.isEmpty() && pane.loading -> FullScreenLoading()
        pane.isEmpty && filtered -> FilteredEmpty(onResetFilters)
        pane.isEmpty -> CentredMessage(stringResource(R.string.inventory_catalogue_empty), InventoryTags.EMPTY)
        else -> CardGrid(gridState) {
            items(pane.items, key = { it.id }) { hamster ->
                InventoryCell(
                    hamster = hamster,
                    amount = null,
                    owned = hamster.id in ownedIds,
                    onOpenCard = onOpenCard,
                )
            }
            when {
                pane.loadingMore -> fullWidthItem("loading_more") {
                    Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(28.dp).testTag(InventoryTags.LOADING_MORE))
                    }
                }
                // A page failed. The pages already loaded stay exactly where
                // they are; only the next one is offered again.
                pane.error != null -> footerError(pane.error, onRetry)
            }
        }
    }
}

/**
 * One cell of either grid.
 *
 * The "xN" pill and the "Not owned" treatment are drawn **over** the card
 * rather than inside it, so `HamsterCard` — which belongs to the booster
 * reveal and is shared with B's screens — needs no new parameter for either.
 * Its own `badge` is the reveal's NEW/DUPLICATE and means something else.
 *
 * The count is shown only from two copies up: "x1" on every cell of a full
 * grid is noise that hides the handful of cells that do carry news.
 */
@Composable
private fun InventoryCell(
    hamster: HamsterDto,
    amount: Int?,
    owned: Boolean,
    onOpenCard: (String) -> Unit,
) {
    Box {
        HamsterCard(
            hamster = hamster,
            compact = true,
            modifier = Modifier
                .alpha(if (owned) 1f else NOT_OWNED_ALPHA)
                .clickable { onOpenCard(hamster.id) },
        )

        if (amount != null && amount > 1) {
            CellPill(
                text = stringResource(R.string.inventory_copies, amount),
                container = MaterialTheme.colorScheme.secondaryContainer,
                content = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .testTag(InventoryTags.count(hamster.id)),
            )
        }

        if (!owned) {
            // Said in words as well as in fading: a dimmed cell alone is
            // ambiguous, and the fading is not visible to everyone.
            CellPill(
                text = stringResource(R.string.inventory_not_owned),
                container = MaterialTheme.colorScheme.surfaceVariant,
                content = MaterialTheme.colorScheme.onSurfaceVariant,
                // Top-left, not bottom: the bottom of a cell is the card's
                // name and rarity, and a pill there sits on top of them.
                // The count badge is top-right, and the two never co-occur
                // anyway — the catalogue carries no amounts.
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .testTag(InventoryTags.notOwned(hamster.id)),
            )
        }
    }
}

@Composable
private fun CellPill(text: String, container: Color, content: Color, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(50),
        color = container,
        contentColor = content,
        // The pill is one thing to a reader and must be one node to a test:
        // without merging, the tag sits on the Surface and the text on a
        // child, and neither node has both.
        modifier = modifier.semantics(mergeDescendants = true) {},
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

/**
 * Asks for the next page once the end of the loaded list comes into view.
 *
 * `itemCount == 0` is excluded because the first page is loaded by the
 * ViewModel, not by scrolling: an empty grid reports no visible item, which
 * would otherwise read as "the end is in view" and fire a request for page 2
 * before page 1 had arrived.
 *
 * [LazyGridState.layoutInfo] is read through a `snapshotFlow` rather than a
 * `derivedStateOf`, so the check runs on scroll frames instead of on every
 * recomposition of the grid.
 */
@Composable
private fun LoadMoreWhenNearEnd(
    gridState: LazyGridState,
    itemCount: Int,
    enabled: Boolean,
    onLoadMore: () -> Unit,
) {
    LaunchedEffect(gridState, itemCount, enabled) {
        if (!enabled || itemCount == 0) return@LaunchedEffect
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .distinctUntilChanged()
            .collect { lastVisible ->
                if (lastVisible >= itemCount - PREFETCH_DISTANCE) onLoadMore()
            }
    }
}

@Composable
private fun CardGrid(
    gridState: LazyGridState,
    content: androidx.compose.foundation.lazy.grid.LazyGridScope.() -> Unit,
) {
    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Adaptive(minSize = CELL_MIN_WIDTH),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize().testTag(InventoryTags.GRID),
        content = content,
    )
}

/** A row of its own inside the grid, however many columns the grid has. */
private fun androidx.compose.foundation.lazy.grid.LazyGridScope.fullWidthItem(
    key: String,
    content: @Composable () -> Unit,
) = item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }

private fun androidx.compose.foundation.lazy.grid.LazyGridScope.footerError(
    error: InventoryError,
    onRetry: () -> Unit,
) = fullWidthItem("footer_error") {
    Column(
        Modifier.fillMaxWidth().padding(16.dp).testTag(InventoryTags.ERROR),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = error.message(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
        )
        TextButton(onClick = onRetry, modifier = Modifier.testTag(InventoryTags.RETRY)) {
            Text(stringResource(R.string.action_retry))
        }
    }
}

@Composable
private fun FullScreenLoading() {
    Box(Modifier.fillMaxSize(), Alignment.Center) {
        CircularProgressIndicator(Modifier.testTag(InventoryTags.LOADING))
    }
}

@Composable
private fun FullScreenError(error: InventoryError, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp).testTag(InventoryTags.ERROR),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = error.message(),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = onRetry, modifier = Modifier.testTag(InventoryTags.RETRY)) {
            Text(stringResource(R.string.action_retry))
        }
    }
}

/**
 * Puts the grid back at the top when the filter changes, and only then.
 *
 * A filter change empties the list, so a scroll position of 200 would be
 * meaningless; but two other things must NOT move the grid, and both would if
 * this were a bare `LaunchedEffect(generation)`:
 *
 * - coming back from a card page, which re-enters composition with the same
 *   filter and a scroll position the nav entry restored;
 * - a rotation, which does the same.
 *
 * The generation last acted on is therefore remembered *saveably*, so it is
 * restored alongside the scroll position and compares equal in both cases.
 */
@Composable
private fun ScrollToTopOnFilterChange(generation: Int, gridState: LazyGridState) {
    var acted by rememberSaveable { mutableIntStateOf(generation) }
    LaunchedEffect(generation) {
        if (generation != acted) {
            acted = generation
            gridState.scrollToItem(0)
        }
    }
}

/** The filter matched nothing. Distinct from "you own nothing": see the call site. */
@Composable
private fun FilteredEmpty(onResetFilters: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp).testTag(InventoryTags.EMPTY),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = stringResource(R.string.inventory_filtered_empty),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = onResetFilters, modifier = Modifier.testTag(FilterTags.RESET)) {
            Text(stringResource(R.string.inventory_reset_filters))
        }
    }
}

@Composable
private fun EmptyCollection(onGoToBooster: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp).testTag(InventoryTags.EMPTY),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.inventory_empty_title), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.inventory_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onGoToBooster, modifier = Modifier.testTag(InventoryTags.GO_TO_BOOSTER)) {
            Text(stringResource(R.string.inventory_go_to_booster))
        }
    }
}

@Composable
private fun CentredMessage(text: String, tag: String) {
    Box(Modifier.fillMaxSize().padding(32.dp).testTag(tag), Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
    }
}

/**
 * The wording comes from the error's kind, never from the server's `message`:
 * that text is English prose written for a log, and "server unreachable" is
 * not something the API said at all. See `net/README.md`.
 */
@Composable
private fun InventoryError.message(): String = when (this) {
    InventoryError.ServerUnreachable -> stringResource(R.string.error_server_unreachable)
    is InventoryError.Unexpected -> stringResource(R.string.error_unexpected, httpStatus)
}

@Preview
@Composable
private fun InventoryCataloguePreview() {
    val cards = Rarity.entries.mapIndexed { i, rarity ->
        HamsterDto(
            id = "preview-$i",
            name = "Hamster IG 00${i}abc",
            description = "preview",
            artist = "@almarts27",
            imageUrl = "",
            sourceUrl = "https://www.instagram.com/p/XXXX/",
            rarity = rarity,
            likes = null,
            tags = emptyList(),
        )
    }
    HamstermindTheme {
        InventoryScreen(
            state = InventoryUiState(
                tab = InventoryTab.CATALOGUE,
                catalogue = CataloguePane(items = cards, pagesLoaded = 1, total = 280),
            ),
            onSelectTab = {},
            onSelectRarity = {},
            onSelectSort = {},
            onResetFilters = {},
            onLoadMore = {},
            onRetry = {},
            onBack = {},
            onGoToBooster = {},
            onOpenCard = {},
        )
    }
}

@Preview
@Composable
private fun InventoryEmptyCollectionPreview() {
    HamstermindTheme {
        InventoryScreen(
            state = InventoryUiState(collection = CollectionPane(loaded = true)),
            onSelectTab = {},
            onSelectRarity = {},
            onSelectSort = {},
            onResetFilters = {},
            onLoadMore = {},
            onRetry = {},
            onBack = {},
            onGoToBooster = {},
            onOpenCard = {},
        )
    }
}
