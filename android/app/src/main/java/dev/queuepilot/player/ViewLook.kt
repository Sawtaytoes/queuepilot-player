package dev.queuepilot.player

import android.util.TypedValue
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

// The look of the app's View cards ([TvUi]) for the cards of a [LazyPage]. A screen that moved
// to Compose without a redesign draws each size, color, and line of text as it did before.

/** [TvUi.text] breaks lines as a TextView does by default. */
private val ViewLineBreak =
    LineBreak(
        LineBreak.Strategy.HighQuality,
        LineBreak.Strictness.Default,
        LineBreak.WordBreak.Default
    )

/** The style of [TvUi.text] at [size], or of [TvUi.title] when [isTitle]. */
@Composable
internal fun viewStyle(size: Int, color: Color, isTitle: Boolean = false): TextStyle {
    val density = LocalDensity.current
    val metrics = LocalResources.current.displayMetrics
    val type = MaterialTheme.typography
    val family = (if (isTitle) type.labelSmall else type.bodyMedium).fontFamily
    val fontScale = LocalConfiguration.current.fontScale
    return remember(size, color, family, density, fontScale) {
        // A View's sp follow Android's font scale only; the theme's density has the Display size.
        val sp = TvUi.textSize(size, density.density / metrics.density)
        val pixels = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, metrics)
        TextStyle(
            color = color,
            fontSize = with(density) { pixels.toSp() },
            fontFamily = family,
            fontFeatureSettings = "kern",
            lineBreak = ViewLineBreak
        )
    }
}

/** Leaves a card's words out of a screen reader when the card's own description has them. */
private fun Modifier.spokenIf(isSpoken: Boolean): Modifier =
    if (isSpoken) this else semantics { hideFromAccessibility() }

/**
 * A line of [TvUi.text] or, when [isTitle], of [TvUi.title]. On a card it is not [isSpoken]: the
 * card has a description.
 */
@Composable
internal fun ViewText(
    text: String,
    size: Int,
    color: Color,
    modifier: Modifier = Modifier,
    isTitle: Boolean = false,
    maxLines: Int = Int.MAX_VALUE,
    isSpoken: Boolean = true
) {
    BasicText(
        text,
        modifier = modifier.spokenIf(isSpoken),
        style = viewStyle(size, color, isTitle),
        overflow = TextOverflow.Ellipsis,
        maxLines = maxLines
    )
}

/** [ViewText] after an icon in the text's color, as [TvUi.withIcon] draws it. */
@Composable
internal fun ViewIconText(
    @DrawableRes icon: Int,
    text: String,
    size: Int,
    color: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    isSpoken: Boolean = true
) {
    val style = viewStyle(size, color)
    val side = with(LocalDensity.current) { (style.fontSize.toPx() * 1.25f).roundToInt().toDp() }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Image(
            painterResource(icon),
            contentDescription = null,
            modifier = Modifier.size(side),
            colorFilter = ColorFilter.tint(color)
        )
        Box(Modifier.width(8.dp))
        BasicText(
            text,
            modifier = Modifier.align(Alignment.Top).spokenIf(isSpoken),
            style = style,
            overflow = TextOverflow.Ellipsis,
            maxLines = maxLines
        )
    }
}

/** The background of [TvUi.shape]: [fill], and an edge as wide as the focus ring if it has one. */
internal fun DrawScope.drawViewShape(fill: Color, edge: Color?, radius: Dp) {
    val ring = maxOf(2, TvTheme.FOCUS_RING_WIDTH.dp.roundToPx())
    val stroke = if (edge == null) 0f else ring.toFloat()
    val from = Offset(stroke / 2, stroke / 2)
    val area = Size(size.width - stroke, size.height - stroke)
    val round = minOf(radius.toPx(), minOf(area.width, area.height) / 2)
    drawRoundRect(fill, from, area, CornerRadius(round))
    if (edge != null) drawRoundRect(edge, from, area, CornerRadius(round), Stroke(stroke))
}

internal fun Modifier.viewShape(fill: Color, radius: Dp, edge: Color? = null): Modifier =
    drawBehind { drawViewShape(fill, edge, radius) }

/** The background of [TvUi.outlined]: [fill] with an edge one pixel wide. */
internal fun Modifier.hairline(fill: Color, edge: Color, radius: Dp): Modifier = drawBehind {
    val area = Size(size.width - 1, size.height - 1)
    val round = CornerRadius(minOf(radius.toPx(), minOf(area.width, area.height) / 2))
    drawRoundRect(fill, Offset(.5f, .5f), area, round)
    drawRoundRect(edge, Offset(.5f, .5f), area, round, Stroke(1f))
}

/**
 * The resting and focused states of [TvUi.focusable]: with focus, the card has the ring and a
 * shadow. [isFocused] is read only while drawing.
 */
internal fun Modifier.viewFocusable(fill: Color, radius: Dp, isFocused: () -> Boolean): Modifier =
    graphicsLayer {
        shadowElevation = if (isFocused()) TvTheme.FOCUS_ELEVATION.dp.toPx() else 0f
        shape = androidx.compose.foundation.shape.RoundedCornerShape(radius)
        clip = false
    }.drawBehind { drawViewShape(fill, if (isFocused()) ViewColors.ring else null, radius) }

/** Reads pictures for the cards of one screen. */
@Stable
internal interface CardArt {
    /** The picture if it is still in memory. */
    fun remembered(thumb: String, width: Int, box: IntSize): ImageBitmap?

    /** The picture [width] pixels wide on the server, decoded to cover a [box] in pixels. */
    fun load(
        thumb: String,
        width: Int,
        box: IntSize,
        isWanted: () -> Boolean,
        done: (ImageBitmap) -> Unit
    )
}

/** [CardArt] from the profile's media server; a card that has left the screen wants none. */
@androidx.media3.common.util.UnstableApi
internal class ServerCardArt(private val host: MainActivity) : CardArt {
    private val request = host.generation

    override fun remembered(thumb: String, width: Int, box: IntSize): ImageBitmap? = ArtworkLoader
        .remembered(host.server(), host.token(), thumb, width, box.width, box.height)
        ?.asImageBitmap()

    override fun load(
        thumb: String,
        width: Int,
        box: IntSize,
        isWanted: () -> Boolean,
        done: (ImageBitmap) -> Unit
    ) = ArtworkLoader.load(
        host,
        host.server(),
        host.token(),
        thumb,
        width,
        box.width,
        box.height,
        { isWanted() && request == host.generation }
    ) { done(it.asImageBitmap()) }
}

/**
 * A card's picture, cropped to fill its box of [size], over [background] until it loads. The picture
 * belongs to its [thumb], so a card that is used again for another title never shows the last one.
 */
@Composable
internal fun CardPicture(
    art: CardArt,
    thumb: String,
    width: Int,
    size: DpSize,
    modifier: Modifier = Modifier,
    background: Color = Color.Transparent
) {
    // Both sides count: a tall poster in a wide box is cropped, and has to be as wide as the box.
    val pixels =
        with(LocalDensity.current) { IntSize(size.width.roundToPx(), size.height.roundToPx()) }
    var picture by remember(art, thumb, pixels) {
        mutableStateOf(if (thumb.isEmpty()) null else art.remembered(thumb, width, pixels))
    }
    if (picture == null && thumb.isNotEmpty()) {
        DisposableEffect(art, thumb, pixels) {
            val isWanted = AtomicBoolean(true)
            art.load(thumb, width, pixels, isWanted::get) { picture = it }
            onDispose { isWanted.set(false) }
        }
    }
    Box(modifier.background(background)) {
        picture?.let {
            Image(
                it,
                contentDescription = null,
                modifier = Modifier.matchParentSize(),
                contentScale = ContentScale.Crop
            )
        }
    }
}
