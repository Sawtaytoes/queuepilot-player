package dev.queuepilot.player

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import kotlinx.coroutines.delay

/**
 * The focused title's backdrop at the top right. It ends above the first row, faded into the page
 * on its left and bottom, so no row and no ruler time is drawn over a picture. The next title's
 * picture fades in over the last one; the last one stays until then, so nothing flashes.
 */
@Composable
internal fun GuideBackdrop(
    state: GuideState,
    actions: GuideActions,
    modifier: Modifier = Modifier
) {
    val page = MaterialTheme.colorScheme.background
    val thumb = state.shown()?.block?.item?.art?.forBackdrop().orEmpty()
    val wanted by rememberUpdatedState(thumb)
    var picture by remember { mutableStateOf<ImageBitmap?>(null) }
    BoxWithConstraints(
        modifier
            .fillMaxWidth(BACKDROP_SHARE)
            .height(BACKDROP_HEIGHT)
            .drawWithCache {
                val side = Brush.horizontalGradient(
                    0f to page,
                    0.30f to page.copy(alpha = 0.72f),
                    0.75f to page.copy(alpha = 0f)
                )
                val foot = Brush.verticalGradient(
                    0.30f to page.copy(alpha = 0f),
                    0.65f to page.copy(alpha = 0.60f),
                    0.92f to page
                )
                // Behind the clock and the date, so a bright picture never washes them out.
                val clock = Brush.radialGradient(
                    0f to page.copy(alpha = 0.88f),
                    0.55f to page.copy(alpha = 0.52f),
                    1f to page.copy(alpha = 0f),
                    center = Offset(size.width, 0f),
                    radius = CLOCK_SCRIM.toPx()
                )
                onDrawWithContent {
                    drawContent()
                    drawRect(clock)
                    drawRect(side)
                    drawRect(foot)
                }
            }
    ) {
        val pixels = with(LocalDensity.current) { maxWidth.roundToPx() to maxHeight.roundToPx() }
        LaunchedEffect(thumb, pixels) {
            var isHere = false
            if (thumb.isNotEmpty()) {
                // A viewer moving fast past titles asks for none of their pictures.
                delay(BACKDROP_DELAY_MS)
                actions.art(thumb, pixels.first, pixels.second) {
                    if (wanted == thumb) {
                        isHere = true
                        picture = it
                    }
                }
                delay(BACKDROP_WAIT_MS)
            }
            // This title has no picture, so the last title's does not stay behind its name.
            if (!isHere) picture = null
        }
        Crossfade(picture, animationSpec = tween(BACKDROP_FADE_MS), label = "backdrop") { shown ->
            if (shown != null) {
                Image(
                    shown,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    alignment = UpperThird
                )
            }
        }
    }
}

private const val BACKDROP_SHARE = 0.66f

/** The top area and the ruler: the first row starts under it. */
private val BACKDROP_HEIGHT = GuideSize.Hero + GuideSize.Ruler
private val CLOCK_SCRIM = 190.dp
private const val BACKDROP_DELAY_MS = 150L
private const val BACKDROP_FADE_MS = 320

/** A picture this late counts as missing; one that comes later still fades in. */
private const val BACKDROP_WAIT_MS = 1_200L
