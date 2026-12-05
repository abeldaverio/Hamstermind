package kr.ac.cau.hamstermind.inventory

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kr.ac.cau.hamstermind.R
import kr.ac.cau.hamstermind.booster.cardImageRequest
import kr.ac.cau.hamstermind.booster.rarityStyle
import kr.ac.cau.hamstermind.net.dto.HamsterDto
import kr.ac.cau.hamstermind.net.dto.Rarity
import kr.ac.cau.hamstermind.ui.openExternalLink
import kr.ac.cau.hamstermind.ui.theme.HamstermindTheme

/**
 * Height of the card image. Fixed rather than driven by the image's own
 * aspect ratio, for two reasons: the artist's name has to be readable without
 * scrolling on a 360 dp phone (a criterion of 6.8), which a full-width square
 * image would push off the bottom; and a box that keeps its size whatever the
 * image does is what stops a failed load from reflowing the page under the
 * reader.
 */
private val IMAGE_HEIGHT = 320.dp

object DetailTags {
    const val IMAGE = "detail_image"
    const val NAME = "detail_name"
    const val ARTIST = "detail_artist"
    const val RARITY = "detail_rarity"
    const val LIKES = "detail_likes"
    const val OWNERSHIP = "detail_ownership"
    const val DESCRIPTION = "detail_description"
    const val TAGS = "detail_tags"
    const val OPEN_POST = "detail_open_post"
    const val ERROR = "detail_error"
    const val LOADING = "detail_loading"
    const val RETRY = "detail_retry"
    const val BACK = "detail_back"
    const val NO_BROWSER = "detail_no_browser"
}

@Composable
fun HamsterDetailRoute(
    hamsterId: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HamsterDetailViewModel = viewModel(
        factory = HamsterDetailViewModel.factory(hamsterId),
    ),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var noBrowser by remember { mutableStateOf(false) }

    HamsterDetailScreen(
        state = state,
        onBack = onBack,
        onRetry = viewModel::retry,
        // A bare emulator image often has no browser at all, which is exactly
        // the setup of a demo: openExternalLink reports that instead of
        // throwing, and the message is shown rather than the crash.
        onOpenPost = { url -> noBrowser = !openExternalLink(context, url) },
        noBrowser = noBrowser,
        modifier = modifier,
    )
}

@Composable
fun HamsterDetailScreen(
    state: HamsterDetailUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onOpenPost: (String) -> Unit,
    modifier: Modifier = Modifier,
    noBrowser: Boolean = false,
) {
    Column(modifier = modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 8.dp, top = 16.dp),
        ) {
            TextButton(onClick = onBack, modifier = Modifier.testTag(DetailTags.BACK)) {
                Text(stringResource(R.string.action_back))
            }
        }

        val hamster = state.hamster
        when {
            state.error != null -> DetailErrorPane(state.error, onRetry)
            state.loading || hamster == null -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                CircularProgressIndicator(Modifier.testTag(DetailTags.LOADING))
            }
            else -> CardBody(hamster, state.ownership, onOpenPost, noBrowser)
        }
    }
}

@Composable
private fun CardBody(
    hamster: HamsterDto,
    ownership: Ownership?,
    onOpenPost: (String) -> Unit,
    noBrowser: Boolean,
) {
    val visual = rarityStyle(hamster.rarity)
    val placeholder = ColorPainter(MaterialTheme.colorScheme.surfaceVariant)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(IMAGE_HEIGHT), Alignment.Center) {
            AsyncImage(
                model = cardImageRequest(LocalContext.current, hamster.imageUrl),
                contentDescription = hamster.name,
                placeholder = placeholder,
                error = placeholder,
                fallback = placeholder,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().testTag(DetailTags.IMAGE),
            )
        }

        Text(
            text = hamster.name,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.testTag(DetailTags.NAME),
        )
        Text(
            text = stringResource(visual.label),
            style = MaterialTheme.typography.titleMedium,
            color = visual.color,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.testTag(DetailTags.RARITY),
        )

        // The attribution, in body type rather than a caption, directly under
        // the name: the whole game is one person's drawings, and 7.7 (#58)
        // asks for this not to read as a footnote.
        Text(
            text = stringResource(R.string.detail_artist, hamster.artist),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.testTag(DetailTags.ARTIST),
        )

        // Hidden rather than shown as "0 likes" while EPIC-1's like counts are
        // still missing (#4): null is "not fetched", and 0 would be a claim
        // about the data that is not true.
        hamster.likes?.let { likes ->
            Text(
                text = stringResource(R.string.detail_likes, NumberFormat.getIntegerInstance().format(likes)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag(DetailTags.LIKES),
            )
        }

        // Absent, not "not owned", when the collection could not be read.
        ownership?.let { OwnershipLine(it) }

        HorizontalDivider()

        Text(
            text = hamster.description,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.testTag(DetailTags.DESCRIPTION),
        )

        // Tags are out of scope and always empty today (#6/#7/#8), so the
        // section disappears rather than leaving an empty heading.
        if (hamster.tags.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().testTag(DetailTags.TAGS),
            ) {
                hamster.tags.forEach { tag ->
                    AssistChip(onClick = {}, enabled = false, label = { Text(tag) })
                }
            }
        }

        postLink(hamster.sourceUrl)?.let { url ->
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = { onOpenPost(url) },
                modifier = Modifier.fillMaxWidth().testTag(DetailTags.OPEN_POST),
            ) {
                Text(stringResource(R.string.detail_view_original))
            }
        }
        if (noBrowser) {
            Text(
                text = stringResource(R.string.error_no_browser),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag(DetailTags.NO_BROWSER),
            )
        }
    }
}

/**
 * The card's original post, or null when there is nothing worth opening.
 *
 * `hamsters.source` is NOT NULL in the schema and `source_url` is required by
 * the frozen contract, so every one of the 280 cards has a real Instagram URL
 * today — checked against the database, not assumed. This is the client being
 * tolerant anyway, because the alternative is bad: a missing or empty value
 * would put a button on screen that opens a blank page, and a deserialiser
 * that refuses the null would replace the whole card with an error over a
 * decoration. A scheme check rather than a non-empty check, because
 * `ACTION_VIEW` on "null" or "n/a" also finds no app and would only ever show
 * the no-browser message.
 */
internal fun postLink(sourceUrl: String?): String? =
    sourceUrl?.trim()?.takeIf { it.startsWith("http://") || it.startsWith("https://") }

@Composable
private fun OwnershipLine(ownership: Ownership) {
    val text = when (ownership) {
        Ownership.NotOwned -> stringResource(R.string.detail_not_owned)
        is Ownership.Owned -> {
            val date = formatObtained(ownership.firstObtainedAt)
            if (date == null) {
                stringResource(R.string.detail_owned_copies, ownership.amount)
            } else {
                stringResource(R.string.detail_owned_since, ownership.amount, date)
            }
        }
    }
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.testTag(DetailTags.OWNERSHIP),
    )
}

/**
 * Null when the server's timestamp cannot be parsed. The date is a nicety on
 * this screen; the copy count is not, so an unreadable date drops the date and
 * keeps the rest rather than taking the line down with it.
 */
internal fun formatObtained(iso: String): String? = try {
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
        .withZone(ZoneId.systemDefault())
        .format(Instant.parse(iso))
} catch (_: java.time.DateTimeException) {
    null
}

@Composable
private fun DetailErrorPane(error: DetailError, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp).testTag(DetailTags.ERROR),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = when (error) {
                DetailError.NotFound -> stringResource(R.string.detail_not_found)
                DetailError.ServerUnreachable -> stringResource(R.string.error_server_unreachable)
                is DetailError.Unexpected -> stringResource(R.string.error_unexpected, error.httpStatus)
            },
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
        // A 404 is not going to become a 200 by asking again: the way out of
        // this one is Back, which is already in the bar above.
        if (error != DetailError.NotFound) {
            Spacer(Modifier.height(16.dp))
            Button(onClick = onRetry, modifier = Modifier.testTag(DetailTags.RETRY)) {
                Text(stringResource(R.string.action_retry))
            }
        }
    }
}

private val previewCard = HamsterDto(
    id = "preview",
    name = "Hamster IG fba15a",
    description = "happy new year everyone",
    artist = "@almarts27",
    imageUrl = "",
    sourceUrl = "https://www.instagram.com/p/XXXX/",
    rarity = Rarity.LEGENDARY,
    likes = 8421,
    tags = emptyList(),
)

@Preview
@Composable
private fun HamsterDetailOwnedPreview() {
    HamstermindTheme {
        HamsterDetailScreen(
            state = HamsterDetailUiState(
                loading = false,
                hamster = previewCard,
                ownership = Ownership.Owned(amount = 7, firstObtainedAt = "2026-12-01T10:00:00Z"),
            ),
            onBack = {},
            onRetry = {},
            onOpenPost = {},
        )
    }
}

@Preview
@Composable
private fun HamsterDetailNotOwnedPreview() {
    HamstermindTheme {
        HamsterDetailScreen(
            state = HamsterDetailUiState(
                loading = false,
                hamster = previewCard.copy(rarity = Rarity.COMMON, likes = null),
                ownership = Ownership.NotOwned,
            ),
            onBack = {},
            onRetry = {},
            onOpenPost = {},
        )
    }
}
