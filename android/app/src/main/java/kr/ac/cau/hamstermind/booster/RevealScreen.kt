package kr.ac.cau.hamstermind.booster

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import kotlinx.coroutines.delay
import kr.ac.cau.hamstermind.R
import kr.ac.cau.hamstermind.net.dto.PackOpeningDto

object RevealTags {
    const val SKIP = "reveal_skip"
    const val CARD = "reveal_card"
}

/**
 * The 5 cards, turned over one by one in the order the API returned them.
 * Tap to move on, or wait: each card stays for its rarity's dwell time.
 *
 * Which card is showing comes from the ViewModel ([revealed]); only the flip
 * animation is local. A card already turned over before a rotation is shown
 * face up straight away, never flipped a second time.
 */
@Composable
fun RevealScreen(
    pack: PackOpeningDto,
    revealed: Int,
    onNext: () -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    // Prefetch all five images as soon as the pack arrives, with the same
    // request the cards display, so each flip finds its image in the cache.
    LaunchedEffect(pack.packOpeningId) {
        val loader = SingletonImageLoader.get(context)
        pack.cards.forEach { loader.enqueue(cardImageRequest(context, it.hamster.imageUrl)) }
    }

    // The card on display: the last one turned over, or the first, face down.
    val index = (revealed - 1).coerceIn(0, pack.cards.lastIndex)
    val card = pack.cards[index]
    val visual = rarityStyle(card.hamster.rarity)
    val faceUp = revealed > 0

    // Moves on by itself, after the card has had its moment.
    LaunchedEffect(revealed) {
        delay(if (faceUp) visual.suspenseMillis + visual.flipMillis + visual.dwellMillis else 700L)
        onNext()
    }

    // Legendary lights the whole screen, from the build-up on.
    val glowAlpha = if (faceUp && visual.fullScreen) 0.55f else 0f
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                if (glowAlpha > 0f) {
                    drawRect(
                        Brush.radialGradient(
                            listOf(visual.color.copy(alpha = glowAlpha), visual.color.copy(alpha = 0.12f)),
                            center = center,
                            radius = size.maxDimension * 0.7f,
                        ),
                    )
                }
            }
            // Tap anywhere to move on; no ripple over the whole screen.
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onNext() },
    ) {
        Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            // Skip at the top, always visible, from the very first step.
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Progress(revealed = revealed, total = pack.cards.size, modifier = Modifier.weight(1f))
                TextButton(onClick = onSkip, modifier = Modifier.testTag(RevealTags.SKIP)) {
                    Text(stringResource(R.string.reveal_skip), fontWeight = FontWeight.Bold)
                }
            }

            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                // A card is about 1.35x taller than wide (square image plus
                // name and rarity). Sized from the height too, so in landscape
                // the whole card fits instead of losing its name off-screen.
                val cardWidth = minOf(320.dp, maxWidth, maxHeight / 1.35f)
                FlippingCard(
                    // A new key per card: each one gets its own flip.
                    key = index,
                    faceUp = faceUp,
                    visual = visual,
                    modifier = Modifier.width(cardWidth).testTag(RevealTags.CARD),
                ) { HamsterCard(card.hamster, Modifier.fillMaxWidth(), badge = card.badge()) }
            }

            Text(
                text = stringResource(if (faceUp) R.string.reveal_tap_next else R.string.reveal_tap_open),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * A card that turns over when [faceUp] becomes true: an optional build-up
 * (suspense), then a flip around the vertical axis.
 *
 * `rememberSaveable` records which card has already been flipped, so after a
 * rotation the current card is shown as it was, not flipped again.
 */
@Composable
private fun FlippingCard(
    key: Int,
    faceUp: Boolean,
    visual: RarityVisual,
    modifier: Modifier = Modifier,
    front: @Composable () -> Unit,
) {
    var flippedUpTo by rememberSaveable { mutableIntStateOf(-1) }
    val alreadyFlipped = faceUp && key <= flippedUpTo
    // 180 = back showing, 0 = face showing.
    val rotation = remember(key) { Animatable(if (alreadyFlipped) 0f else 180f) }
    val suspense = remember(key) { Animatable(if (alreadyFlipped || visual.suspenseMillis == 0) 1f else 0f) }

    LaunchedEffect(key, faceUp) {
        if (!faceUp || alreadyFlipped) return@LaunchedEffect
        if (visual.suspenseMillis > 0) {
            suspense.animateTo(1f, tween(visual.suspenseMillis, easing = FastOutSlowInEasing))
        }
        rotation.animateTo(0f, tween(visual.flipMillis, easing = FastOutSlowInEasing))
        flippedUpTo = key
    }

    val pulse by rememberInfiniteTransition(label = "glow").animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "glowPulse",
    )
    val showingFront = rotation.value <= 90f
    // The glow announces a high rarity during the build-up, then stays.
    val glowStrength = if (!visual.glow) 0f else if (showingFront) pulse else suspense.value * pulse

    Box(
        modifier = modifier
            .drawBehind {
                if (glowStrength > 0f) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(visual.color.copy(alpha = 0.6f * glowStrength), Color.Transparent),
                        ),
                        radius = size.maxDimension * 0.85f,
                    )
                }
            }
            .scale(if (showingFront) 1f else 0.92f + 0.08f * suspense.value)
            .graphicsLayer {
                rotationY = rotation.value
                cameraDistance = 12f * density
            },
    ) {
        if (showingFront) {
            front()
        } else {
            // Counter-rotated: the back is seen from behind during the flip,
            // so without this its text reads mirrored.
            CardBack(
                visual = visual,
                buildUp = suspense.value,
                modifier = Modifier.fillMaxWidth().graphicsLayer { rotationY = 180f },
            )
        }
    }
}

@Composable
private fun CardBack(visual: RarityVisual, buildUp: Float, modifier: Modifier = Modifier) {
    // The back is neutral until the build-up starts: before that it gives
    // nothing away about the rarity underneath.
    val accent = if (visual.suspenseMillis > 0) visual.color.copy(alpha = buildUp) else Color.Transparent
    Card(
        modifier = modifier.padding(0.dp),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(3.dp, accent),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .size(220.dp)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "?",
                        style = MaterialTheme.typography.displayLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                Text(
                    stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
        }
    }
}

/** One dot per card; filled once turned over. */
@Composable
private fun Progress(revealed: Int, total: Int, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(total) { i ->
            Box(
                Modifier
                    .size(10.dp)
                    .background(
                        if (i < revealed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        CircleShape,
                    ),
            )
        }
    }
}

internal fun kr.ac.cau.hamstermind.net.dto.PackCardDto.badge(): CardBadge =
    if (wasNew) CardBadge.NEW else CardBadge.DUPLICATE
