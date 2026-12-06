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
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.animation.core.LinearEasing
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.Dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import androidx.compose.ui.draw.clip

object RevealTags {
    const val SKIP = "reveal_skip"
    const val CARD = "reveal_card"
}

/**
 * The 5 cards, turned over one by one from the most common to the rarest
 * (sorted by the ViewModel, see `inRevealOrder`).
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

    // The pack tears open and the cards come out before the first card back
    // shows. Saved, and keyed on the opening: a rotation after the intro does
    // not replay it, and a screen restored mid-reveal (revealed > 0) skips it.
    var packOpened by rememberSaveable(pack.packOpeningId) { mutableStateOf(revealed > 0) }

    // Moves on by itself, after the card has had its moment. Not during the
    // intro: the first card back is not on screen yet.
    LaunchedEffect(revealed, packOpened) {
        if (!packOpened) return@LaunchedEffect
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
            // Tap anywhere to move on; no ripple over the whole screen. During
            // the intro a tap only cuts the intro short: it must not turn the
            // first card over before the player has even seen its back.
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                if (packOpened) onNext() else packOpened = true
            },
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
                if (!packOpened) {
                    PackOpeningIntro(
                        cardWidth = cardWidth,
                        cardCount = pack.cards.size,
                        onDone = { packOpened = true },
                    )
                    return@BoxWithConstraints
                }
                FlippingCard(
                    // A new key per card: each one gets its own flip.
                    key = index,
                    faceUp = faceUp,
                    visual = visual,
                    modifier = Modifier.width(cardWidth).testTag(RevealTags.CARD),
                ) { HamsterCard(card.hamster, Modifier.fillMaxWidth(), badge = card.badge()) }
            }

            Text(
                // Blank during the intro, so the line keeps its height and the
                // card does not jump when the hint appears.
                text = if (!packOpened) "" else stringResource(if (faceUp) R.string.reveal_tap_next else R.string.reveal_tap_open),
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
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(3.dp, accent),
    ) {
        // The artwork is the whole back: the hamster emblem on cocoa, framed
        // in gold — the same character as the launcher icon and the pack.
        // Sized by its own aspect ratio so it lines up with the face-up card
        // it turns into.
        Image(
            painter = painterResource(R.drawable.ic_card_back),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.fillMaxWidth().aspectRatio(CARD_BACK_RATIO),
        )
    }
}

/** Width over height of `ic_card_back` (100 x 135), close to a face-up HamsterCard. */
private const val CARD_BACK_RATIO = 100f / 135f

/** How long the pack-opening intro lasts, before the first card back. */
internal const val PACK_INTRO_MILLIS = 2_800

/** Where the pack tears, as a fraction of its height: inside the top gold crimp of `ic_booster_pack`. */
private const val TEAR_LINE = 0.14f

/**
 * The booster opening (#63), staged like a real pack:
 *
 * 1. the pack arrives and shakes;
 * 2. its top strip tears off — and only then does anything else move;
 * 3. the five cards slide straight up out of the opening, as one stack;
 * 4. once fully out, they fan out above the pack;
 * 5. the pack drops away and the cards gather into one face-down card,
 *    exactly where and as big as the card back the reveal starts on.
 *
 * The cards are cut off at the tear line until they are out: what is below
 * the opening is inside the pack and is never drawn, so no edge of a card can
 * show above a pack that is still closed, beside it, or through the gaps of
 * its crimped bottom. They are also narrower than the opening, and only fan
 * out once clear of it.
 *
 * Purely cosmetic: the cards were recorded by the server before this starts.
 * One clock drives everything ([PACK_INTRO_MILLIS], linear); each element
 * reads its own slice of it, so the whole choreography is the table of time
 * ranges below rather than a chain of callbacks.
 */
@Composable
private fun PackOpeningIntro(cardWidth: Dp, cardCount: Int, onDone: () -> Unit) {
    val clock = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        clock.animateTo(1f, tween(PACK_INTRO_MILLIS, easing = LinearEasing))
        onDone()
    }
    // The timeline. Each step starts once the previous one is visibly over.
    //
    // Functions, not values, and only ever called from a `graphicsLayer` or a
    // draw block: reading the clock there invalidates the layer and nothing
    // else. Read in the composable body, it would recompose the whole intro on
    // every frame, which is what made the cards stutter as they gathered.
    val timeline = remember(clock) { IntroTimeline { clock.value } }

    val packWidth = cardWidth * 0.85f
    val packHeight = packWidth / PACK_RATIO
    // Narrower than the opening (the pack's body is 80 % of its width).
    val smallScale = 0.55f
    val glow = MaterialTheme.colorScheme.primaryContainer
    val cardShape = RoundedCornerShape(16.dp)
    val cardBack = painterResource(R.drawable.ic_card_back)

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                // A flash of light from the opening as it tears.
                val burst = timeline.burst()
                if (burst > 0f) {
                    drawCircle(
                        Brush.radialGradient(listOf(glow.copy(alpha = 0.9f * burst), Color.Transparent)),
                        radius = size.minDimension * 0.6f,
                        center = center.copy(y = center.y + packHeight.toPx() * (TEAR_LINE - 0.5f)),
                    )
                }
            },
    ) {
        // The cards, in a layer cut at the opening while they come out.
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    if (timeline.outOfThePack()) {
                        drawContent()
                    } else {
                        val opening = size.height / 2f + packHeight.toPx() * (TEAR_LINE - 0.5f)
                        clipRect(bottom = opening) { this@drawWithContent.drawContent() }
                    }
                },
        ) {
            repeat(cardCount) { i ->
                // -2..2: the card's place in the fan, centre card at 0.
                val slot = i - (cardCount - 1) / 2f
                Image(
                    painter = cardBack,
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    // Laid out ONCE, at the size of the card back the reveal
                    // starts on, and shrunk by the layer's scale. Animating
                    // the layout width instead re-measured the five cards and
                    // re-rendered their vector on every frame of the gather.
                    // The layer's clip scales with it, so the corners match
                    // the CardBack it hands over to.
                    modifier = Modifier
                        .width(cardWidth)
                        .aspectRatio(CARD_BACK_RATIO)
                        .graphicsLayer {
                            val rise = timeline.rise()
                            val fan = timeline.fan()
                            val gather = timeline.gather()
                            val scale = smallScale + (1f - smallScale) * gather
                            scaleX = scale
                            scaleY = scale

                            val cardHeight = cardWidth.toPx() * smallScale / CARD_BACK_RATIO
                            val opening = packHeight.toPx() * (TEAR_LINE - 0.5f)
                            // Fully inside -> fully out (bottom just above the
                            // opening). "Inside" puts the TOP card of the stack,
                            // the one raised most by stackY below, under the
                            // opening: measured from the bottom card, the top of
                            // the stack would already show above a closed pack.
                            val stackHeight = (cardCount - 1) * 3.dp.toPx()
                            val inside = opening + cardHeight / 2f + stackHeight + 2.dp.toPx()
                            val out = opening - cardHeight / 2f - 10.dp.toPx()
                            // A stack, not one card: each a little higher and
                            // to the side, so its edges show as it comes out.
                            val stackX = slot * 2.dp.toPx()
                            val stackY = -i * 3.dp.toPx()
                            val y = inside + (out - inside) * rise + stackY
                            val fanX = slot * 34.dp.toPx()
                            val fanY = abs(slot) * 8.dp.toPx()
                            val spread = fan * (1f - gather)
                            translationX = (stackX + (fanX - stackX) * spread) * (1f - gather)
                            translationY = (y + fanY * spread) * (1f - gather)
                            rotationZ = slot * 10f * spread
                            shape = cardShape
                            clip = true
                        },
                )
            }
        }

        // The pack body, below the tear: it shakes, then falls away. Drawn
        // over the cards, so what is still inside stays hidden behind it.
        PackPart(packWidth, keepTop = false) {
            val appear = timeline.appear()
            val leave = timeline.leave()
            scaleX = 0.6f + 0.4f * appear
            scaleY = 0.6f + 0.4f * appear
            rotationZ = timeline.shake()
            translationY = leave * packHeight.toPx() * 1.1f
            alpha = appear * (1f - leave)
        }
        // The torn-off strip: flies up and away, spinning.
        PackPart(packWidth, keepTop = true) {
            val appear = timeline.appear()
            val tear = timeline.tear()
            scaleX = 0.6f + 0.4f * appear
            scaleY = 0.6f + 0.4f * appear
            rotationZ = timeline.shake() + 35f * tear
            translationY = -tear * packHeight.toPx() * 0.6f
            translationX = tear * 70.dp.toPx()
            alpha = appear * (1f - tear)
        }
    }
}

/**
 * The time ranges of [PackOpeningIntro], as fractions of [PACK_INTRO_MILLIS].
 * [t] is read on every call, so each step is only evaluated where it is drawn.
 */
private class IntroTimeline(private val t: () -> Float) {
    /** Progress through [from]..[to] of the intro, eased. */
    private fun phase(from: Float, to: Float) =
        FastOutSlowInEasing.transform(((t() - from) / (to - from)).coerceIn(0f, 1f))

    fun appear() = phase(0.00f, 0.10f)
    fun shake(): Float {
        val p = ((t() - 0.10f) / 0.18f).coerceIn(0f, 1f)
        return sin(p * PI.toFloat() * 6f) * 5f * (1f - p)
    }
    fun tear() = phase(0.28f, 0.40f)
    fun burst() = sin(((t() - 0.30f) / 0.30f).coerceIn(0f, 1f) * PI.toFloat())
    fun rise() = phase(0.42f, 0.62f)
    fun fan() = phase(0.62f, 0.74f)
    fun leave() = phase(0.70f, 0.84f)
    fun gather() = phase(0.82f, 1.00f)

    /** Until then a card may still be partly inside the pack, so the cut at the opening applies. */
    fun outOfThePack() = t() >= 0.62f
}

/** One half of the pack, cut along [TEAR_LINE]: the strip above it or the body below. */
@Composable
private fun PackPart(width: Dp, keepTop: Boolean, layer: GraphicsLayerScope.() -> Unit) {
    Image(
        painter = painterResource(R.drawable.ic_booster_pack),
        contentDescription = null,
        modifier = Modifier
            .width(width)
            .aspectRatio(PACK_RATIO)
            .graphicsLayer(layer)
            .drawWithContent {
                val cut = size.height * TEAR_LINE
                if (keepTop) {
                    clipRect(bottom = cut) { this@drawWithContent.drawContent() }
                } else {
                    clipRect(top = cut) { this@drawWithContent.drawContent() }
                }
            },
    )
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
