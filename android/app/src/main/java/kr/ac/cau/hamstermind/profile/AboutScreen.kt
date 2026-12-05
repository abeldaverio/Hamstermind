package kr.ac.cau.hamstermind.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kr.ac.cau.hamstermind.BuildConfig
import kr.ac.cau.hamstermind.R
import kr.ac.cau.hamstermind.ui.openExternalLink
import kr.ac.cau.hamstermind.ui.theme.HamstermindTheme

/**
 * The artist's Instagram account.
 *
 * Written here and not read from the API on purpose, and the distinction
 * matters. The attribution *on a card* (#49) reads `hamster.artist` and must
 * keep doing so: the day a card from another source enters the database, that
 * line has to change with the row. This screen makes a different claim — who
 * the game as a whole is built on — which is a fact about the project and not
 * about a row. No endpoint lists the catalogue's artists, and deriving the
 * credits from a page of `GET /hamsters` would credit whoever happened to be
 * on page 1.
 *
 * Today both answers are the same person: all 280 cards carry `@almarts27`,
 * checked against the database rather than assumed.
 */
private const val ARTIST_INSTAGRAM = "https://www.instagram.com/almarts27/"

object AboutTags {
    const val SCREEN = "about_screen"
    const val CONTENT = "about_content"
    const val BACK = "about_back"
    const val APP = "about_app"
    const val VERSION = "about_version"
    const val ARTIST = "about_artist"
    const val INSTAGRAM = "about_instagram"
    const val COURSE = "about_course"
    const val NON_COMMERCIAL = "about_non_commercial"
    const val NO_BROWSER = "about_no_browser"
}

@Composable
fun AboutRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var noBrowser by remember { mutableStateOf(false) }

    AboutScreen(
        onBack = onBack,
        onOpenInstagram = { noBrowser = !openExternalLink(context, ARTIST_INSTAGRAM) },
        noBrowser = noBrowser,
        modifier = modifier,
    )
}

/**
 * Game name, who drew every card, the course it was written for, and the fact
 * that none of it is sold (#58).
 *
 * It has no ViewModel and nothing to load, which is deliberate: a credits
 * screen that can fail to appear is a credits screen that is sometimes absent,
 * and the one thing this screen owes the artist is to always be there.
 */
@Composable
fun AboutScreen(
    onBack: () -> Unit,
    onOpenInstagram: () -> Unit,
    modifier: Modifier = Modifier,
    noBrowser: Boolean = false,
    version: String = BuildConfig.VERSION_NAME,
) {
    Column(modifier = modifier.fillMaxSize().testTag(AboutTags.SCREEN)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onBack, modifier = Modifier.testTag(AboutTags.BACK)) {
                Text(stringResource(R.string.action_back))
            }
            Text(
                text = stringResource(R.string.about_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp)
                .testTag(AboutTags.CONTENT),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.testTag(AboutTags.APP),
            )
            Text(
                text = stringResource(R.string.about_version, version),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag(AboutTags.VERSION),
            )

            HorizontalDivider()

            // First section, and in body type rather than a caption. A game
            // that displays a curation score built on someone else's drawings
            // and credits them in six-point grey at the bottom has not
            // credited them.
            Text(
                text = stringResource(R.string.about_artist_heading),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.about_artist),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.testTag(AboutTags.ARTIST),
            )
            OutlinedButton(
                onClick = onOpenInstagram,
                modifier = Modifier.fillMaxWidth().testTag(AboutTags.INSTAGRAM),
            ) {
                Text(stringResource(R.string.about_instagram))
            }
            if (noBrowser) {
                Text(
                    text = stringResource(R.string.error_no_browser),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag(AboutTags.NO_BROWSER),
                )
            }

            HorizontalDivider()

            Text(
                text = stringResource(R.string.about_course_heading),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.about_course),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag(AboutTags.COURSE),
            )
            Text(
                text = stringResource(R.string.about_non_commercial),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag(AboutTags.NON_COMMERCIAL),
            )
        }
    }
}

@Preview
@Composable
private fun AboutPreview() {
    HamstermindTheme {
        AboutScreen(onBack = {}, onOpenInstagram = {}, version = "0.1.0")
    }
}
