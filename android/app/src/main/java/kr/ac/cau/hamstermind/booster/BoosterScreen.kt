package kr.ac.cau.hamstermind.booster

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import kr.ac.cau.hamstermind.net.dto.PackOpeningDto
import kr.ac.cau.hamstermind.net.dto.Rarity
import kr.ac.cau.hamstermind.ui.theme.HamstermindTheme

object BoosterTags {
    const val STOCK = "booster_stock"
    const val COUNTDOWN = "booster_countdown"
    const val OPEN = "booster_open"
}

/** The logged-in home screen (#38): how many boosters, and when the next one comes. */
@Composable
fun BoosterRoute(
    onLogout: () -> Unit,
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

    BoosterScreen(
        state = state,
        onOpen = viewModel::openPack,
        onDismissOpened = viewModel::dismissOpened,
        onRetry = viewModel::refresh,
        onLogout = onLogout,
        modifier = modifier,
    )
}

@Composable
fun BoosterScreen(
    state: BoosterUiState,
    onOpen: () -> Unit,
    onDismissOpened: () -> Unit,
    onRetry: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
) {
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
            TextButton(onClick = onLogout) { Text(stringResource(R.string.action_logout)) }
        }

        state.error?.let { ErrorLine(it, onRetry) }

        val opened = state.opened
        if (opened != null) {
            OpenedPack(opened, onDismiss = onDismissOpened)
        } else {
            StockPanel(state, onOpen)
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

/**
 * The five cards of the pack just opened, plainly listed. The staged reveal,
 * the images and the rarity effects are #39; the NEW badge is #40.
 */
@Composable
private fun OpenedPack(opened: PackOpeningDto, onDismiss: () -> Unit) {
    Text(stringResource(R.string.booster_opened_title), style = MaterialTheme.typography.titleLarge)
    opened.cards.forEach { card ->
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(card.hamster.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(card.hamster.rarity.label()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    Spacer(Modifier.height(4.dp))
    Text(
        text = when (opened.packCreditLeft) {
            0 -> stringResource(R.string.booster_none)
            else -> pluralStringResource(R.plurals.booster_left, opened.packCreditLeft, opened.packCreditLeft)
        },
        style = MaterialTheme.typography.bodyLarge,
    )
    Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.booster_done))
    }
}

@Composable
private fun ErrorLine(error: BoosterError, onRetry: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = when (error) {
                BoosterError.ServerUnreachable -> stringResource(R.string.error_server_unreachable)
                BoosterError.NoPackAvailable -> stringResource(R.string.booster_error_none)
                is BoosterError.Unexpected -> stringResource(R.string.error_unexpected, error.httpStatus)
            },
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        if (error == BoosterError.ServerUnreachable) {
            TextButton(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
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

private fun Rarity.label(): Int = when (this) {
    Rarity.COMMON -> R.string.rarity_common
    Rarity.RARE -> R.string.rarity_rare
    Rarity.ULTRA_RARE -> R.string.rarity_ultra_rare
    Rarity.LEGENDARY -> R.string.rarity_legendary
}

@Preview(showBackground = true, name = "3 boosters")
@Composable
private fun AvailablePreview() = HamstermindTheme {
    BoosterScreen(BoosterUiState(loading = false, credit = 3, secondsLeft = 412), {}, {}, {}, {})
}

@Preview(showBackground = true, name = "Full")
@Composable
private fun FullPreview() = HamstermindTheme {
    BoosterScreen(BoosterUiState(loading = false, credit = 10), {}, {}, {}, {})
}

@Preview(showBackground = true, name = "Empty")
@Composable
private fun EmptyPreview() = HamstermindTheme {
    BoosterScreen(BoosterUiState(loading = false, credit = 0, secondsLeft = 95), {}, {}, {}, {})
}
