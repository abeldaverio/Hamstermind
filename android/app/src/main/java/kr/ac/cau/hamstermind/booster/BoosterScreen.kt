package kr.ac.cau.hamstermind.booster

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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

object BoosterTags {
    const val STOCK = "booster_stock"
    const val COUNTDOWN = "booster_countdown"
    const val OPEN = "booster_open"
    const val ERROR = "booster_error"
    const val REFRESH = "booster_refresh"
    const val SETTINGS = "booster_settings"
    const val PSEUDO = "booster_pseudo"
    const val INVENTORY = "booster_inventory"
    const val SHOWCASE = "booster_showcase"
}

/** The logged-in home screen (#38): how many boosters, and when the next one comes. */
@Composable
fun BoosterRoute(
    onLogout: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenInventory: () -> Unit,
    onOpenShowcase: () -> Unit,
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
        onOpenShowcase = onOpenShowcase,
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
    onOpenShowcase: () -> Unit = {},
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onOpenSettings, modifier = Modifier.testTag(BoosterTags.SETTINGS)) {
                Text(stringResource(R.string.action_settings))
            }
            TextButton(onClick = onLogout) { Text(stringResource(R.string.action_logout)) }
        }
        state.pseudo?.let {
            Text(
                stringResource(R.string.booster_signed_in_as, it),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag(BoosterTags.PSEUDO),
            )
        }

        state.error?.let { ErrorLine(it, onRetry) }

        StockPanel(state, onOpen)

        // The inventory (#47) hangs off the home screen rather than the header
        // row: it is a destination, not a utility like Settings and Log out,
        // and a third TextButton up there squeezes the title on a 360 dp
        // phone. It moves under the profile when #55 exists.
        OutlinedButton(
            onClick = onOpenInventory,
            modifier = Modifier.fillMaxWidth().testTag(BoosterTags.INVENTORY),
        ) {
            Text(stringResource(R.string.action_inventory))
        }

        OutlinedButton(
            onClick = onOpenShowcase,
            modifier = Modifier.fillMaxWidth().testTag(BoosterTags.SHOWCASE),
        ) {
            Text(stringResource(R.string.action_showcase))
        }
    }
}

@Composable
private fun StockPanel(state: BoosterUiState, onOpen: () -> Unit) {
    if (state.stock == Stock.LOADING) {
        Box(Modifier.fillMaxWidth().padding(48.dp)) { CircularProgressIndicator(Modifier.align(Alignment.Center)) }
        return
    }

    Card(Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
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
    }

    Button(
        onClick = onOpen,
        enabled = state.canOpen,
        modifier = Modifier.fillMaxWidth().testTag(BoosterTags.OPEN),
    ) {
        if (state.opening) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        } else {
            Text(stringResource(R.string.booster_open))
        }
    }
}

@Composable
private fun ErrorLine(error: BoosterError, onRetry: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = when (error) {
                BoosterError.ServerUnreachable -> stringResource(R.string.error_server_unreachable)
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
    BoosterScreen(BoosterUiState(loading = false, credit = 10), {}, {}, {}, {}, {}, {})
}

@Preview(showBackground = true, name = "Empty")
@Composable
private fun EmptyPreview() = HamstermindTheme {
    BoosterScreen(BoosterUiState(loading = false, credit = 0, secondsLeft = 95), {}, {}, {}, {}, {}, {})
}
