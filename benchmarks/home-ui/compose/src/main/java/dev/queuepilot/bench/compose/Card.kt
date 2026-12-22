package dev.queuepilot.bench.compose

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import dev.queuepilot.bench.shared.Catalog
import dev.queuepilot.bench.shared.Look
import dev.queuepilot.bench.shared.Probe

@Composable
fun Card(
    row: Int,
    column: Int,
    catalog: Catalog,
    type: Type,
    probe: Probe,
    requester: FocusRequester?,
    onFocus: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val id = Look.cardId(row, column)
    val title = Look.title(row, column)
    var isFocused by remember { mutableStateOf(false) }
    val scale = animateFloatAsState(
        if (isFocused) Look.FOCUS_SCALE else 1f,
        tween(Look.FOCUS_MS),
        label = "scale"
    )
    Column(
        modifier
            .size(Look.CARD_WIDTH.dp, Look.CARD_HEIGHT.dp)
            .then(if (requester != null) Modifier.focusRequester(requester) else Modifier)
            .onFocusChanged {
                if (it.isFocused && !isFocused) {
                    probe.focused(id)
                    onFocus(title)
                }
                isFocused = it.isFocused
            }
            // Focus stays in the rows at their top and right ends.
            .focusProperties {
                if (row == 0) up = FocusRequester.Cancel
                if (column == Look.COLUMNS - 1) right = FocusRequester.Cancel
            }
            .clickable(interactionSource = null, indication = null) {}
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
    ) {
        Box(
            Modifier
                .size(Look.CARD_WIDTH.dp, Look.FRAME_HEIGHT.dp)
                .drawWithContent {
                    drawContent()
                    if (isFocused) drawRing(id, probe)
                }
                .padding(Look.RING_WIDTH.dp)
                .background(Palette.placeholder)
        ) {
            val picture = rememberPicture(
                Look.poster(title),
                Look.POSTER_WIDTH,
                Look.POSTER_HEIGHT
            )
            picture?.let {
                Image(it, null, Modifier.size(Look.POSTER_WIDTH.dp, Look.POSTER_HEIGHT.dp))
            }
        }
        Spacer(Modifier.height(Look.TITLE_GAP.dp))
        Line(catalog.titles[title], type.title, Modifier.height(Look.TITLE_LINE.dp))
        Line(catalog.subtitles[title], type.subtitle, Modifier.height(Look.SUBTITLE_LINE.dp))
    }
}

/** The focus ring, inside the edges of what it surrounds. */
fun ContentDrawScope.drawRing(id: String, probe: Probe) {
    val width = Look.RING_WIDTH.dp.toPx()
    drawRect(
        color = Palette.ring,
        topLeft = Offset(width / 2, width / 2),
        size = Size(size.width - width, size.height - width),
        style = Stroke(width)
    )
    probe.ringDrawn(id)
}
