package kr.ac.cau.hamstermind.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kr.ac.cau.hamstermind.R
import kr.ac.cau.hamstermind.net.dto.ByRarityDto
import kr.ac.cau.hamstermind.net.dto.CompletionDto
import kr.ac.cau.hamstermind.net.dto.RarityProgressDto
import kr.ac.cau.hamstermind.ui.theme.HamstermindTheme

object ProfileTags {
    const val SCREEN = "profile_screen"
    const val CONTENT = "profile_content"
    const val PSEUDO = "profile_pseudo"
    const val MEMBER_SINCE = "profile_member_since"
    const val COMPLETION = "profile_completion"
    const val COMPLETION_BAR = "profile_completion_bar"
    const val SHOWCASE_TITLE = "profile_showcase_title"
    const val SHOWCASE_SCORE = "profile_showcase_score"
    const val SHOWCASE_EMPTY = "profile_showcase_empty"
    const val EDIT_SHOWCASE = "profile_edit_showcase"
    const val VIEW_PLAYER = "profile_view_player"
    const val ABOUT = "profile_about"
    const val SETTINGS = "profile_settings"
    const val BACK = "profile_back"
    const val LOADING = "profile_loading"
    const val ERROR = "profile_error"
    const val RETRY = "profile_retry"
}

@Composable
fun ProfileRoute(
    onBack: () -> Unit,
    onEditShowcase: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenCard: (String) -> Unit,
    onViewPlayer: () -> Unit,
    onOpenAbout: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ProfileViewModel = viewModel(factory = ProfileViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    // Every ON_START, not just the first composition: coming back from the
    // editor must show the showcase that was saved, and this screen is not
    // recomposed from scratch when it is popped back to.
    LifecycleStartEffect(Unit) {
        viewModel.load()
        onStopOrDispose {}
    }

    ProfileScreen(
        state = state,
        onBack = onBack,
        onEditShowcase = onEditShowcase,
        onOpenSettings = onOpenSettings,
        onOpenCard = onOpenCard,
        onViewPlayer = onViewPlayer,
        onOpenAbout = onOpenAbout,
        onRetry = viewModel::retry,
        modifier = modifier,
    )
}

@Composable
fun ProfileScreen(
    state: ProfileUiState,
    onBack: () -> Unit,
    onEditShowcase: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenCard: (String) -> Unit,
    onViewPlayer: () -> Unit,
    onOpenAbout: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize().testTag(ProfileTags.SCREEN)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onBack, modifier = Modifier.testTag(ProfileTags.BACK)) {
                Text(stringResource(R.string.action_back))
            }
            Text(
                text = stringResource(R.string.profile_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
            )
            TextButton(onClick = onOpenSettings, modifier = Modifier.testTag(ProfileTags.SETTINGS)) {
                Text(stringResource(R.string.action_settings))
            }
        }

        when (state) {
            ProfileUiState.Loading -> Centered {
                CircularProgressIndicator(Modifier.testTag(ProfileTags.LOADING))
            }

            ProfileUiState.Error -> Centered {
                Text(
                    text = stringResource(R.string.profile_error),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag(ProfileTags.ERROR),
                )
                Button(onClick = onRetry, modifier = Modifier.testTag(ProfileTags.RETRY)) {
                    Text(stringResource(R.string.action_retry))
                }
            }

            is ProfileUiState.Content -> ProfileContent(
                content = state,
                onEditShowcase = onEditShowcase,
                onOpenCard = onOpenCard,
                onViewPlayer = onViewPlayer,
                onOpenAbout = onOpenAbout,
            )
        }
    }
}

@Composable
private fun ProfileContent(
    content: ProfileUiState.Content,
    onEditShowcase: () -> Unit,
    onOpenCard: (String) -> Unit,
    onViewPlayer: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            // The grid is square and the breakdown is four rows: on a short
            // screen this does not fit, so the whole thing scrolls. Which is
            // also why the grid cannot be a lazy grid — see ShowcaseGrid.
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag(ProfileTags.CONTENT),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = content.pseudo,
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.testTag(ProfileTags.PSEUDO),
        )
        Text(
            text = stringResource(R.string.profile_member_since, formatSignupDate(content.createdAt)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag(ProfileTags.MEMBER_SINCE),
        )

        HorizontalDivider()

        Text(
            text = stringResource(
                R.string.inventory_completion,
                content.completion.owned,
                content.completion.total,
                // The server rounds to one decimal; this only makes sure 40.0
                // prints as "40.0" and not as "40".
                String.format(Locale.ROOT, "%.1f", content.completion.percent),
            ),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.testTag(ProfileTags.COMPLETION),
        )
        LinearProgressIndicator(
            progress = {
                val total = content.completion.total
                if (total == 0) 0f else (content.completion.owned.toFloat() / total).coerceIn(0f, 1f)
            },
            modifier = Modifier.fillMaxWidth().height(8.dp).testTag(ProfileTags.COMPLETION_BAR),
        )
        CompletionByRarity(content.completion.byRarity)

        HorizontalDivider()

        Text(
            text = content.showcaseTitle ?: stringResource(R.string.profile_showcase_untitled),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.testTag(ProfileTags.SHOWCASE_TITLE),
        )
        Text(
            text = stringResource(R.string.profile_showcase_score, content.score, SHOWCASE_SCORE_MAX),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag(ProfileTags.SHOWCASE_SCORE),
        )

        if (!content.hasShowcase) {
            Text(
                text = stringResource(R.string.profile_showcase_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag(ProfileTags.SHOWCASE_EMPTY),
            )
        }

        // Drawn empty or full: the nine cells are the showcase, and a player
        // with three cards needs to see the six that are still free.
        ShowcaseGrid(
            slots = content.slots,
            // Read-only here: a tap opens the card, it does not pick one.
            // That is the whole difference with the editor, and `onClear` left
            // null is what expresses it.
            onSlotClick = { position -> content.slots[position]?.let { onOpenCard(it.id) } },
            modifier = Modifier.fillMaxWidth(),
        )

        Button(
            onClick = onEditShowcase,
            modifier = Modifier.fillMaxWidth().testTag(ProfileTags.EDIT_SHOWCASE),
        ) {
            Text(stringResource(R.string.profile_edit_showcase))
        }

        // Secondary, and under the player's own showcase on purpose: #57 is
        // the answer to "mine is composed, now whose can I look at".
        OutlinedButton(
            onClick = onViewPlayer,
            modifier = Modifier.fillMaxWidth().testTag(ProfileTags.VIEW_PLAYER),
        ) {
            Text(stringResource(R.string.profile_view_player))
        }

        // One tap from the profile, which is the ceiling #58 sets, and last on
        // the page rather than in the header: the credits must be easy to
        // find, not in the way of the three things a player came here for.
        TextButton(
            onClick = onOpenAbout,
            modifier = Modifier.fillMaxWidth().testTag(ProfileTags.ABOUT),
        ) {
            Text(stringResource(R.string.profile_about))
        }
    }
}

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        content()
    }
}

/**
 * The API sends an ISO 8601 instant; a player wants a date in their own
 * locale and timezone. An unparseable value falls back to the raw string
 * rather than crashing the screen: a date is decoration here, and the
 * completion figures next to it are not.
 */
internal fun formatSignupDate(iso: String): String = runCatching {
    DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)
        .withLocale(Locale.getDefault())
        .format(Instant.parse(iso).atZone(ZoneId.systemDefault()))
}.getOrDefault(iso)

@Preview
@Composable
private fun ProfilePreview() {
    HamstermindTheme {
        ProfileScreen(
            state = ProfileUiState.Content(
                pseudo = "leo-dev",
                createdAt = "2026-11-18T09:12:00.000Z",
                completion = CompletionDto(
                    owned = 47,
                    total = 280,
                    percent = 16.8,
                    byRarity = ByRarityDto(
                        common = RarityProgressDto(30, 145),
                        rare = RarityProgressDto(13, 86),
                        ultraRare = RarityProgressDto(3, 39),
                        legendary = RarityProgressDto(1, 10),
                    ),
                ),
                showcaseTitle = "My nine best",
                slots = emptyMap(),
                score = 0,
            ),
            onBack = {},
            onEditShowcase = {},
            onOpenSettings = {},
            onOpenCard = {},
            onViewPlayer = {},
            onOpenAbout = {},
            onRetry = {},
        )
    }
}
