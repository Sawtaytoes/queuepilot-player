package dev.queuepilot.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text

private val TileWidth = 200.dp
private val TileHeight = 112.dp

/** Room around the cards, so the row does not cut a focused card's lift, ring, or shadow. */
private val TilePad = 10.dp

/** The media server's own Continue watching row, under the guide. OK opens the title. */
@Composable
internal fun GuideContinue(
    state: GuideState,
    actions: GuideActions,
    focusers: GuideFocusers,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val entries = state.continues.orEmpty().take(state.tiles)
    Column(modifier.padding(top = 22.dp)) {
        // The media server's own row: it names that server, never the provider, and never
        // implies that a queue plays it next.
        Row(Modifier.padding(start = TilePad), verticalAlignment = Alignment.Bottom) {
            Text(
                "Continue watching",
                style = type.headlineSmall,
                color = colors.onBackground,
                modifier = Modifier.alignByBaseline().semantics { heading() }
            )
            Spacer(Modifier.width(10.dp))
            Text(
                state.source,
                style = type.bodyMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.alignByBaseline()
            )
        }
        Spacer(Modifier.height(6.dp))
        if (state.continueNote.isNotEmpty() || entries.isEmpty()) {
            Text(
                state.continueNote.ifEmpty { "Nothing to continue yet." },
                style = type.bodyLarge,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(start = TilePad)
            )
            return@Column
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(TilePad),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Each card is keyed by its title, so a focused card keeps its focus when the row
            // comes back in another order (GuideState.showContinues).
            entries.forEachIndexed { index, entry ->
                key(entry.tileKey(index)) { GuideTile(index, entry, state, actions, focusers) }
            }
        }
    }
}

@Composable
private fun GuideTile(
    index: Int,
    entry: PlexCatalog.Entry,
    state: GuideState,
    actions: GuideActions,
    focusers: GuideFocusers
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val place = GuideFocus.Tile(index)
    val focus = remember { mutableStateOf(false) }
    val isFocused by focus
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.05f else 1f,
        animationSpec = tween(120),
        label = "tileScale"
    )
    GuidePlaceEffect(place, focusers)
    Column(
        Modifier
            .width(TileWidth)
            .zIndex(if (isFocused) 1f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                clip = false
            }
            .guidePlace(place, state, focusers, focus) { actions.openTile(index) }
            .semantics(mergeDescendants = true) {
                contentDescription = entry.spoken() + ". Continue watching"
            }
    ) {
        Box(
            Modifier
                .size(TileWidth, TileHeight)
                .shadow(if (isFocused) 14.dp else 0.dp, BlockShape, clip = false)
                .clip(BlockShape)
                .background(colors.surface)
                .ring(isFocused, colors.border)
        ) {
            GuideArtImage(entry.thumb(), TileWidth, TileHeight, actions, Modifier.matchParentSize())
            if (entry.resume() > 0 && entry.duration() > 0) {
                val progress = (entry.resume().toFloat() / entry.duration()).coerceIn(0f, 1f)
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth(progress)
                        .height(4.dp)
                        .background(colors.secondary)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            entry.primary(),
            style = type.titleMedium,
            color = if (isFocused) colors.onBackground else colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        val line = entry.secondary()
        if (line.isNotEmpty()) {
            Text(
                line,
                style = type.bodyMedium,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
