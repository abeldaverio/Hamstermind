package kr.ac.cau.hamstermind.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import coil3.compose.AsyncImage
import kr.ac.cau.hamstermind.R
import kr.ac.cau.hamstermind.booster.cardImageRequest

object CardImageTags {
    /** Shown over a card whose image failed to load. */
    const val BROKEN = "card_image_broken"
}

/**
 * A card's picture, for all three places that show one: the inventory grid,
 * the booster reveal (both through HamsterCard) and the showcase cells, plus
 * the card sheet (#64).
 *
 * - while loading: a flat `surfaceVariant` block the size of the image, so
 *   the layout does not jump when the picture arrives;
 * - on failure (a dead URL, no network, Instagram refusing): the same block
 *   with a hamster outline over it, so a broken card reads as "picture
 *   missing" rather than as an empty frame — and only that cell is affected,
 *   the rest of the list keeps loading.
 *
 * The outline is a separate Image over the block rather than Coil's `error`
 * painter: a vector given as `error` is scaled by the same [contentScale] as
 * the photo and, with Crop, blown up past the edges of the cell.
 */
@Composable
fun CardImage(
    url: String,
    contentDescription: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val placeholder = ColorPainter(MaterialTheme.colorScheme.surfaceVariant)
    var failed by remember(url) { mutableStateOf(false) }

    Box(modifier, contentAlignment = Alignment.Center) {
        AsyncImage(
            model = cardImageRequest(LocalContext.current, url),
            contentDescription = contentDescription,
            placeholder = placeholder,
            error = placeholder,
            fallback = placeholder,
            contentScale = contentScale,
            onSuccess = { failed = false },
            onError = {
                failed = true
                // Coil reports nothing by itself: without this line a broken
                // image is a grey square with no cause anywhere.
                android.util.Log.w("CardImage", "failed to load $url", it.result.throwable)
            },
            modifier = Modifier.fillMaxSize(),
        )
        if (failed) {
            Image(
                painter = painterResource(R.drawable.ic_hamster_head),
                contentDescription = null,
                colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth(0.4f).testTag(CardImageTags.BROKEN),
            )
        }
    }
}
