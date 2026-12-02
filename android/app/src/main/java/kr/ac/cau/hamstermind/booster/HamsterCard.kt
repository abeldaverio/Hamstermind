package kr.ac.cau.hamstermind.booster

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import kr.ac.cau.hamstermind.net.dto.HamsterDto

/**
 * Pixel size every card image is decoded at. Explicit, so Coil never decodes a
 * full-resolution image only to draw it 300 dp wide: that is what makes the
 * reveal stutter on an entry-level phone. The source images are 320 to 640 px,
 * so this costs no visible detail.
 */
const val CARD_IMAGE_PX = 640

/**
 * The image request for a card. Used both to display and to prefetch, so the
 * prefetched entry is the exact one the display looks up in the cache.
 */
fun cardImageRequest(context: Context, url: String): ImageRequest =
    ImageRequest.Builder(context)
        .data(url)
        .size(CARD_IMAGE_PX)
        .crossfade(true)
        .build()

/** A face-up card: image, name, rarity, framed in its rarity's colour. */
@Composable
fun HamsterCard(
    hamster: HamsterDto,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val visual = rarityStyle(hamster.rarity)
    val placeholder = ColorPainter(MaterialTheme.colorScheme.surfaceVariant)

    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(visual.borderWidth, visual.color),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(Modifier.padding(if (compact) 6.dp else 12.dp)) {
            // A placeholder for the whole load, and on failure: never an
            // empty frame where a card should be.
            AsyncImage(
                model = cardImageRequest(LocalContext.current, hamster.imageUrl),
                contentDescription = hamster.name,
                placeholder = placeholder,
                error = placeholder,
                fallback = placeholder,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(12.dp)),
            )
            Text(
                text = hamster.name,
                style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = if (compact) 1 else 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                text = stringResource(visual.label),
                style = MaterialTheme.typography.labelMedium,
                color = visual.color,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}
