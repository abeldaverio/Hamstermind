package kr.ac.cau.hamstermind.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kr.ac.cau.hamstermind.R

// The three non-content states of a screen (#64), shared by B and C so that a
// spinner, an empty page or a failure looks the same wherever it happens.
// Each takes the screen's own test tags rather than defining new ones: the UI
// tests written before this file keep finding what they look for.

/** Waiting on the network, with nothing to show yet. */
@Composable
fun LoadingState(modifier: Modifier = Modifier, indicatorTag: String? = null) {
    Box(modifier.fillMaxSize(), Alignment.Center) {
        CircularProgressIndicator(indicatorTag?.let { Modifier.testTag(it) } ?: Modifier)
    }
}

/**
 * Nothing to show, and that is not a failure: a message, and the way out when
 * there is one ("Open your first booster", "Reset filters").
 */
@Composable
fun EmptyState(
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    actionTag: String? = null,
) {
    Column(
        modifier = modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        body?.let {
            Spacer(Modifier.height(8.dp))
            Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(24.dp))
            Button(onClick = onAction, modifier = actionTag?.let { Modifier.testTag(it) } ?: Modifier) {
                Text(actionLabel)
            }
        }
    }
}

/**
 * A load failed and nothing is on screen: the reason, and Retry.
 *
 * Retry reruns the call only; the screen's local state (filters, the tab, a
 * showcase being edited) lives in its ViewModel and is not reset by it.
 * [onRetry] null hides the button, for the failures that asking again cannot
 * fix (a 404).
 */
@Composable
fun ErrorState(
    message: String,
    onRetry: (() -> Unit)?,
    modifier: Modifier = Modifier,
    retryTag: String? = null,
) {
    Column(
        modifier = modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(message, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        if (onRetry != null) {
            Spacer(Modifier.height(16.dp))
            Button(onClick = onRetry, modifier = retryTag?.let { Modifier.testTag(it) } ?: Modifier) {
                Text(stringResource(R.string.action_retry))
            }
        }
    }
}
