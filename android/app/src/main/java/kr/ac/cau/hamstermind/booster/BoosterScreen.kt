package kr.ac.cau.hamstermind.booster

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kr.ac.cau.hamstermind.R
import kr.ac.cau.hamstermind.ui.theme.HamstermindTheme
import kr.ac.cau.hamstermind.ui.components.networkErrorMessage
import kr.ac.cau.hamstermind.ui.components.ScreenHeader
import androidx.annotation.StringRes
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CardDefaults
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import kr.ac.cau.hamstermind.net.dto.Rarity
import kr.ac.cau.hamstermind.ui.theme.newBadgeColor
import kr.ac.cau.hamstermind.ui.theme.onNewBadgeColor
import kr.ac.cau.hamstermind.ui.theme.rarityColor

object BoosterTags {
    const val STOCK = "booster_stock"
    const val COUNTDOWN = "booster_countdown"
    const val OPEN = "booster_open"
    const val ERROR = "booster_error"
    const val REFRESH = "booster_refresh"
    const val SETTINGS = "booster_settings"
    const val PSEUDO = "booster_pseudo"
    const val INVENTORY = "booster_inventory"
    const val PROFILE = "booster_profile"
}

/** The logged-in home screen (#38): how many boosters, and when the next one comes. */
@Composable
fun BoosterRoute(
    onLogout: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenInventory: () -> Unit,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BoosterViewModel = viewModel(factory = BoosterViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    // ON_START / ON_STOP: refresh on every return to the foreground, and no
    // ticking while hidden. The tick itself lives in the ViewModel.
    LifecycleStartEffect(viewModel) {
        viewModel.onStart()
        onStopOrDispose { viewModel.onStop() }
    }

    // Back during the reveal skips to the summary, back on the summary
    // closes it. It never "cancels" anything: the cards were recorded by the
    // server before the first one was shown.
    BackHandler(enabled = state.opened != null) {
        if (state.showSummary) viewModel.dismissOpened() else viewModel.skipToSummary()
    }

    BoosterScreen(
        state = state,
        onOpen = viewModel::openPack,
        onRevealNext = viewModel::revealNext,
        onSkip = viewModel::skipToSummary,
        onDismissOpened = viewModel::dismissOpened,
        onRetry = viewModel::refresh,
        onLogout = onLogout,
        onOpenSettings = onOpenSettings,
        onOpenInventory = onOpenInventory,
        onOpenProfile = onOpenProfile,
        modifier = modifier,
    )
}

@Composable
fun BoosterScreen(
    state: BoosterUiState,
    onOpen: () -> Unit,
    onRevealNext: () -> Unit,
    onSkip: () -> Unit,
    onDismissOpened: () -> Unit,
    onRetry: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenSettings: () -> Unit = {},
    onOpenInventory: () -> Unit = {},
    onOpenProfile: () -> Unit = {},
) {
    // An opened pack takes the whole screen: the reveal, then the summary.
    val opened = state.opened
    if (opened != null) {
        if (state.showSummary) {
            PackResultScreen(opened, state.secondsLeft, onDone = onDismissOpened, modifier = modifier)
        } else {
            RevealScreen(opened, state.revealed, onNext = onRevealNext, onSkip = onSkip, modifier = modifier)
        }
        return
    }

    Column(modifier = modifier.fillMaxSize()) {
        // The same bar as every other screen, with no Back: this is the root.
        ScreenHeader(title = stringResource(R.string.app_name), onBack = null) {
            TextButton(onClick = onOpenSettings, modifier = Modifier.testTag(BoosterTags.SETTINGS)) {
                Text(stringResource(R.string.action_settings))
            }
            TextButton(onClick = onLogout) { Text(stringResource(R.string.action_logout)) }
        }
        // The screen is filled, not stacked from the top: the pack grows with
        // the height there is, and the two tiles sit at the bottom. Still a
        // scrolling column, with the screen's height as its MINIMUM, so the
        // spacers' weights share out what is left on a tall phone and shrink
        // to nothing on a short one or in landscape, where it scrolls instead.
        BoxWithConstraints(Modifier.fillMaxSize()) {
        // About 40 % of the height, never smaller than before and never so
        // big that the button leaves a short screen.
        val packHeight = (maxHeight * 0.42f).coerceIn(PACK_MIN_HEIGHT, PACK_MAX_HEIGHT)
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            state.pseudo?.let {
                Text(
                    stringResource(R.string.booster_signed_in_as, it),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().testTag(BoosterTags.PSEUDO),
                )
            }

            state.error?.let { ErrorLine(it, onRetry) }

            Spacer(Modifier.weight(0.4f))
            StockPanel(state, onOpen, packHeight)
            Spacer(Modifier.weight(1f))

            // The two destinations, side by side under the pack: they are
            // places to go, not utilities like Settings and Log out, and as
            // tiles they read as part of the game rather than as a form.
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                DestinationTile(
                    title = R.string.action_inventory,
                    hint = R.string.home_inventory_hint,
                    onClick = onOpenInventory,
                    modifier = Modifier.weight(1f).testTag(BoosterTags.INVENTORY),
                ) { RarityFan() }
                DestinationTile(
                    title = R.string.action_profile,
                    hint = R.string.home_profile_hint,
                    onClick = onOpenProfile,
                    modifier = Modifier.weight(1f).testTag(BoosterTags.PROFILE),
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_hamster_head),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary),
                        modifier = Modifier.size(32.dp),
                    )
                }
            }
        }
        }
    }
}

/**
 * Bounds of the pack's height, which otherwise follows the screen's. The
 * spinner reserves the same height, so nothing jumps when GET /me answers.
 */
private val PACK_MIN_HEIGHT = 250.dp
private val PACK_MAX_HEIGHT = 400.dp

@Composable
private fun StockPanel(state: BoosterUiState, onOpen: () -> Unit, packHeight: Dp) {
    if (state.stock == Stock.LOADING) {
        Box(Modifier.fillMaxWidth().height(packHeight), Alignment.Center) { CircularProgressIndicator() }
        return
    }

    BoosterPack(credit = state.credit, canOpen = state.canOpen, onOpen = onOpen, height = packHeight)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // The headline answers "how many do I have"...
        Text(
            text = when (state.stock) {
                Stock.FULL -> stringResource(R.string.booster_stock_full, PACK_CREDIT_CAP)
                Stock.EMPTY -> stringResource(R.string.booster_none)
                else -> pluralStringResource(R.plurals.booster_count, state.credit, state.credit)
            },
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.testTag(BoosterTags.STOCK),
        )

        // ...and this one "how long until the next one". Hidden when full:
        // the server stops accruing at the cap. Larger when the stock is
        // empty, since then it is the only thing that matters.
        if (state.stock != Stock.FULL) {
            val countdown = when {
                state.awaitingServer || state.secondsLeft == 0L -> stringResource(R.string.booster_arriving)
                state.secondsLeft != null ->
                    stringResource(R.string.booster_next_in, formatCountdown(state.secondsLeft))
                else -> null
            }
            countdown?.let {
                Text(
                    text = it,
                    style = if (state.stock == Stock.EMPTY) {
                        MaterialTheme.typography.titleLarge
                    } else {
                        MaterialTheme.typography.bodyLarge
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag(BoosterTags.COUNTDOWN),
                )
            }
        }
    }

    Button(
        onClick = onOpen,
        enabled = state.canOpen,
        modifier = Modifier.fillMaxWidth().height(52.dp).testTag(BoosterTags.OPEN),
    ) {
        if (state.opening) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        } else {
            Text(stringResource(R.string.booster_open), style = MaterialTheme.typography.titleMedium)
        }
    }
}

/**
 * The pack itself, the hero of the home screen (#63). It floats while there
 * is something to open, and is greyed out and still when there is not — so
 * "can I open one?" is answered before any text is read.
 *
 * Tapping it opens a booster, exactly like the button: same `onOpen`, same
 * `canOpen` guard, so it adds no second way to send two openings. No content
 * description: the button under it says the same thing in words.
 */
@Composable
private fun BoosterPack(credit: Int, canOpen: Boolean, onOpen: () -> Unit, height: Dp) {
    val active = credit > 0
    val bob by rememberInfiniteTransition(label = "pack").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1_800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "packBob",
    )
    val greyscale = remember { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }) }

    Box(Modifier.height(height), contentAlignment = Alignment.TopEnd) {
        Image(
            painter = painterResource(R.drawable.ic_booster_pack),
            contentDescription = null,
            colorFilter = if (active) null else greyscale,
            modifier = Modifier
                .padding(top = 12.dp, end = 12.dp)
                .fillMaxHeight()
                .aspectRatio(PACK_RATIO)
                .graphicsLayer {
                    if (active) {
                        translationY = -6.dp.toPx() * bob
                        rotationZ = -2f + 4f * bob
                    } else {
                        alpha = 0.55f
                    }
                }
                .clickable(
                    enabled = canOpen,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onOpen,
                ),
        )
        if (active) {
            Text(
                text = stringResource(R.string.booster_pack_count, credit),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = onNewBadgeColor,
                modifier = Modifier
                    .background(newBadgeColor, RoundedCornerShape(50))
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
    }
}

/** Width over height of `ic_booster_pack` (200 x 280). Shared with the opening intro of RevealScreen. */
internal const val PACK_RATIO = 200f / 280f

/** A place to go from the home screen: a small picture, a name, one line on what is there. */
@Composable
private fun DestinationTile(
    @StringRes title: Int,
    @StringRes hint: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    picture: @Composable () -> Unit,
) {
    Card(
        onClick = onClick,
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.height(36.dp), contentAlignment = Alignment.CenterStart) { picture() }
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Four tiny cards fanned out, one per rarity: the inventory tile's picture. */
@Composable
private fun RarityFan() {
    Box {
        Rarity.entries.forEachIndexed { i, rarity ->
            Box(
                Modifier
                    .padding(start = (i * 14).dp)
                    .graphicsLayer { rotationZ = -12f + 8f * i }
                    .size(width = 20.dp, height = 28.dp)
                    .background(rarityColor(rarity), RoundedCornerShape(4.dp))
                    .border(1.5.dp, MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(4.dp)),
            )
        }
    }
}

@Composable
private fun ErrorLine(error: BoosterError, onRetry: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = when (error) {
                BoosterError.ServerUnreachable -> networkErrorMessage()
                BoosterError.MaybeOpened -> stringResource(R.string.booster_error_maybe_opened)
                BoosterError.NoPackAvailable -> stringResource(R.string.booster_error_none)
                is BoosterError.Unexpected -> stringResource(R.string.error_unexpected, error.httpStatus)
            },
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f).testTag(BoosterTags.ERROR),
        )
        // Retry and Refresh both ask GET /me again; neither ever re-sends an
        // opening. "Refresh" for the lost opening, since nothing is retried.
        when (error) {
            BoosterError.ServerUnreachable ->
                TextButton(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
            BoosterError.MaybeOpened ->
                TextButton(onClick = onRetry, modifier = Modifier.testTag(BoosterTags.REFRESH)) {
                    Text(stringResource(R.string.action_refresh))
                }
            else -> Unit
        }
    }
}

/** 412 -> "6:52", 4000 -> "1:06:40". */
internal fun formatCountdown(seconds: Long): String {
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

@Preview(showBackground = true, name = "3 boosters")
@Composable
private fun AvailablePreview() = HamstermindTheme {
    BoosterScreen(BoosterUiState(loading = false, credit = 3, secondsLeft = 412), {}, {}, {}, {}, {}, {})
}

@Preview(showBackground = true, name = "Full")
@Composable
private fun FullPreview() = HamstermindTheme {
    BoosterScreen(BoosterUiState(loading = false, credit = PACK_CREDIT_CAP), {}, {}, {}, {}, {}, {})
}

@Preview(showBackground = true, name = "Empty")
@Composable
private fun EmptyPreview() = HamstermindTheme {
    BoosterScreen(BoosterUiState(loading = false, credit = 0, secondsLeft = 95), {}, {}, {}, {}, {}, {})
}
