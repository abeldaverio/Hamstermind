package kr.ac.cau.hamstermind.booster

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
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
import kr.ac.cau.hamstermind.R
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

/**
 * Whether the player already owned the card when it was drawn (`was_new`).
 * There is no currency and no recycling: a duplicate has no use, and it is
 * labelled as such without pretending otherwise.
 */
enum class CardBadge { NEW, DUPLICATE }

object CardTags {
    const val BADGE_NEW = "card_badge_new"
    const val BADGE_DUPLICATE = "card_badge_duplicate"
}

/** A face-up card: image, name, rarity, framed in its rarity's colour. */
@Composable
fun HamsterCard(
    hamster: HamsterDto,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    badge: CardBadge? = null,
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
            Box {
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
                badge?.let { Badge(it, compact, Modifier.align(Alignment.TopStart).padding(8.dp)) }
            }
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

/**
 * NEW is loud, DUPLICATE is quiet: telling them apart must not need reading,
 * and a duplicate is not news.
 */
@Composable
private fun Badge(badge: CardBadge, compact: Boolean, modifier: Modifier = Modifier) {
    val new = badge == CardBadge.NEW
    Text(
        text = stringResource(if (new) R.string.badge_new else R.string.badge_duplicate),
        style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = if (new) Color.White else MaterialTheme.colorScheme.onSurface,
        modifier = modifier
            .testTag(if (new) CardTags.BADGE_NEW else CardTags.BADGE_DUPLICATE)
            .background(
                if (new) Color(0xFFE53935) else MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                RoundedCornerShape(50),
            )
            .padding(horizontal = if (compact) 8.dp else 12.dp, vertical = 4.dp),
    )
}
