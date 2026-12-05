package kr.ac.cau.hamstermind.profile

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import java.util.Locale
import kr.ac.cau.hamstermind.R
import kr.ac.cau.hamstermind.net.dto.HamsterDto
import kr.ac.cau.hamstermind.net.dto.Rarity
import kr.ac.cau.hamstermind.ui.theme.HamstermindTheme

object PublicProfileTags {
    const val SCREEN = "public_profile_screen"
    const val CONTENT = "public_profile_content"
    const val BACK = "public_profile_back"
    const val FIELD = "public_profile_field"
    const val SEARCH = "public_profile_search"
    const val HINT = "public_profile_hint"
    const val LOADING = "public_profile_loading"
    const val PSEUDO = "public_profile_pseudo"
    const val MEMBER_SINCE = "public_profile_member_since"
    const val COMPLETION = "public_profile_completion"
    const val SHOWCASE_TITLE = "public_profile_showcase_title"
    const val SHOWCASE_SCORE = "public_profile_showcase_score"
    const val SHOWCASE_EMPTY = "public_profile_showcase_empty"
    const val MESSAGE = "public_profile_message"
    const val RETRY = "public_profile_retry"
}

@Composable
fun PublicProfileRoute(
    onBack: () -> Unit,
    onOpenCard: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PublicProfileViewModel = viewModel(factory = PublicProfileViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()

    // No load on start, unlike the profile: there is nothing to load until a
    // pseudo has been typed, and re-running the last search on every ON_START
    // would re-fetch a stranger's profile every time the player comes back
    // from a card page.
    PublicProfileScreen(
        state = state,
        query = query,
        onQueryChange = viewModel::onQueryChange,
        onSearch = viewModel::search,
        onRetry = viewModel::retry,
        onBack = onBack,
        onOpenCard = onOpenCard,
        modifier = modifier,
    )
}

/**
 * Another player's showcase, read-only (#57).
 *
 * ## Read-only is expressed by what is not passed
 *
 * [ShowcaseGrid] is called without `onClear`, so no remove button is drawn,
 * and there is no Save, no title field and no editor entry point anywhere on
 * this screen. The grid is the same composable the owner's profile and the
 * editor use, so an identical showcase is laid out identically — the ticket
 * asks for exactly that, and for no second copy of the grid.
 *
 * ## The lookup stays on screen
 *
 * The field is part of the scrolling content rather than a pinned header:
 * looking up three players in a row is the point of this screen during the
 * presentation, and keeping the field above the result means never going back
 * to the profile to search again.
 */
@Composable
fun PublicProfileScreen(
    state: PublicProfileUiState,
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    onOpenCard: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize().testTag(PublicProfileTags.SCREEN)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 8.dp, end = 24.dp, top = 16.dp),
        ) {
            TextButton(onClick = onBack, modifier = Modifier.testTag(PublicProfileTags.BACK)) {
                Text(stringResource(R.string.action_back))
            }
            Text(
                text = stringResource(R.string.public_profile_title),
                style = MaterialTheme.typography.headlineSmall,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag(PublicProfileTags.CONTENT),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                label = { Text(stringResource(R.string.public_profile_field)) },
                singleLine = true,
                // The pseudo is case-insensitive server-side, so a capital is
                // harmless; autocorrect is not — it rewrites pseudos into
                // words.
                keyboardOptions = KeyboardOptions(
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Search,
                ),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                modifier = Modifier.fillMaxWidth().testTag(PublicProfileTags.FIELD),
            )
            Button(
                onClick = onSearch,
                // A blank field asks nothing. Disabled rather than silently
                // ignored, so the control says so before it is tapped.
                enabled = query.isNotBlank() && state != PublicProfileUiState.Loading,
                modifier = Modifier.fillMaxWidth().testTag(PublicProfileTags.SEARCH),
            ) {
                Text(stringResource(R.string.public_profile_search))
            }

            when (state) {
                PublicProfileUiState.Idle -> Message(R.string.public_profile_hint, PublicProfileTags.HINT)

                PublicProfileUiState.Loading -> Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator(Modifier.testTag(PublicProfileTags.LOADING))
                }

                PublicProfileUiState.NotFound ->
                    Message(R.string.public_profile_not_found, PublicProfileTags.MESSAGE)

                PublicProfileUiState.InvalidPseudo ->
                    Message(R.string.public_profile_invalid, PublicProfileTags.MESSAGE)

                PublicProfileUiState.Unreachable -> {
                    Message(R.string.public_profile_unreachable, PublicProfileTags.MESSAGE)
                    RetryButton(onRetry)
                }

                is PublicProfileUiState.Failed -> {
                    Text(
                        text = stringResource(R.string.public_profile_failed, state.httpStatus),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag(PublicProfileTags.MESSAGE),
                    )
                    RetryButton(onRetry)
                }

                is PublicProfileUiState.Content -> PublicProfileContent(state, onOpenCard)
            }
        }
    }
}

@Composable
private fun PublicProfileContent(
    content: PublicProfileUiState.Content,
    onOpenCard: (String) -> Unit,
) {
    HorizontalDivider()

    Text(
        text = content.pseudo,
        style = MaterialTheme.typography.headlineMedium,
        modifier = Modifier.testTag(PublicProfileTags.PSEUDO),
    )
    Text(
        text = stringResource(R.string.profile_member_since, formatSignupDate(content.createdAt)),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag(PublicProfileTags.MEMBER_SINCE),
    )
    Text(
        // Only the percentage: the public profile carries no owned/total pair,
        // and printing "? / 280" next to it would be inventing a figure.
        text = stringResource(
            R.string.public_profile_completion,
            String.format(Locale.ROOT, "%.1f", content.completionPercent),
        ),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.testTag(PublicProfileTags.COMPLETION),
    )

    HorizontalDivider()

    Text(
        text = content.showcaseTitle ?: stringResource(R.string.public_profile_showcase_untitled),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.testTag(PublicProfileTags.SHOWCASE_TITLE),
    )
    Text(
        text = stringResource(R.string.profile_showcase_score, content.score, SHOWCASE_SCORE_MAX),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag(PublicProfileTags.SHOWCASE_SCORE),
    )

    if (!content.hasShowcase) {
        Text(
            text = stringResource(R.string.public_profile_showcase_empty),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag(PublicProfileTags.SHOWCASE_EMPTY),
        )
    }

    // Drawn even when empty, and for the same reason as on the owner's
    // profile: the nine cells are the showcase. A player with two cards on
    // display is showing two out of nine, which the grid says and a list of
    // two cards does not.
    ShowcaseGrid(
        slots = content.slots,
        onSlotClick = { position -> content.slots[position]?.let { onOpenCard(it.id) } },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun Message(@StringRes resId: Int, testTag: String) {
    Text(
        text = stringResource(resId),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag(testTag),
    )
}

@Composable
private fun RetryButton(onRetry: () -> Unit) {
    Button(onClick = onRetry, modifier = Modifier.testTag(PublicProfileTags.RETRY)) {
        Text(stringResource(R.string.action_retry))
    }
}

@Preview
@Composable
private fun PublicProfilePreview() {
    HamstermindTheme {
        PublicProfileScreen(
            state = PublicProfileUiState.Content(
                pseudo = "demo",
                createdAt = "2026-11-18T09:12:00.000Z",
                completionPercent = 41.7,
                showcaseTitle = "The best nine",
                slots = mapOf(
                    5 to HamsterDto(
                        id = "card-5",
                        name = "Hamster 5",
                        description = "d",
                        artist = "@almarts27",
                        imageUrl = "",
                        sourceUrl = "https://www.instagram.com/p/5/",
                        rarity = Rarity.LEGENDARY,
                        likes = null,
                        tags = emptyList(),
                    ),
                ),
                score = 30,
            ),
            query = "demo",
            onQueryChange = {},
            onSearch = {},
            onRetry = {},
            onBack = {},
            onOpenCard = {},
        )
    }
}
