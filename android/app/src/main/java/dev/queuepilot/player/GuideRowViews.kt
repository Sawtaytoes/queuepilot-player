package dev.queuepilot.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text

/** A block's corner radius, in dp; the bedtime notches keep clear of its curve. */
internal const val BLOCK_CORNER = 6f

internal val BlockShape = RoundedCornerShape(BLOCK_CORNER.dp)

/** A stop marker that has come in whole fades in this fast. */
private const val MARKER_FADE_MS = 120

/** A focused place draws the ring in [color]; nothing else on Home does. */
internal fun Modifier.ring(isFocused: Boolean, color: Color): Modifier = if (isFocused) {
    border(BorderStroke(TvTheme.FOCUS_RING_WIDTH.dp, color), BlockShape)
} else {
    this
}

/** One queue: its name, faces, and audience on the left, its lineup on the timeline. */
@Composable
internal fun GuideRowView(
    queue: GuideQueue,
    state: GuideState,
    actions: GuideActions,
    focusers: GuideFocusers,
    scroll: GuideScroll,
    labeler: GuideLabeler,
    modifier: Modifier = Modifier
) {
    Row(modifier.fillMaxWidth().height(GuideSize.Row)) {
        GuideHead(queue, state, actions, focusers, Modifier.width(GuideSize.Head).fillMaxHeight())
        Box(Modifier.weight(1f).fillMaxHeight().clipToBounds()) {
            val cell = state.cell(queue.id)
            val plan = state.plan(queue.id)
            val row = (cell as? GuideCell.Loaded)?.row
            if (row != null && plan != null) {
                GuideBlocks(queue, row, plan, state, actions, focusers, scroll, labeler)
            } else {
                GuideMessage(queue, cell, state, actions, focusers)
            }
            // The Now line with a subtle accent glow, at the timeline's start until it scrolls away.
            GuideNowLine(scroll)
            GuideBedtimeNotches(queue, state, scroll)
        }
    }
}

/** The left column: the queue's name, up to three faces, and who it is for. OK: its full queue. */
@Composable
private fun GuideHead(
    queue: GuideQueue,
    state: GuideState,
    actions: GuideActions,
    focusers: GuideFocusers,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val place = GuideFocus.Head(queue.id)
    val focus = remember { mutableStateOf(false) }
    val isFocused by focus
    GuidePlaceEffect(place, focusers)
    Column(
        modifier
            .padding(end = 10.dp)
            .guidePlace(place, state, focusers, focus) { actions.openQueue(queue.id) }
            .semantics(mergeDescendants = true) {
                contentDescription =
                    listOf(queue.title, queue.audience, queue.playsAs, "Up next")
                        .filter { it.isNotBlank() }
                        .joinToString(". ")
            }
            .clip(BlockShape)
            .background(
                if (isFocused) colors.surfaceVariant else colors.background.copy(alpha = 0f)
            )
            .ring(isFocused, colors.border)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            queue.title,
            style = type.titleLarge,
            color = colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            val people = remember(queue.people) { GuidePeople(queue.people) }
            if (people.ids.isNotEmpty()) {
                GuideFaces(people, state, 22.dp)
                Spacer(Modifier.width(8.dp))
            }
            Text(
                queue.audience,
                style = type.bodyMedium,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** A row's blocks on the time scale, then its stop marker. Only blocks near the view compose. */
@Composable
private fun GuideBlocks(
    queue: GuideQueue,
    row: GuideRow,
    plan: GuidePlan,
    state: GuideState,
    actions: GuideActions,
    focusers: GuideFocusers,
    scroll: GuideScroll,
    labeler: GuideLabeler
) {
    val offset = state.offset
    val viewport = state.viewport
    val stop = state.stopWidth
    val near = plan.blocks.filter { it.x1 > offset - viewport && it.x0 < offset + viewport * 2 }
    Box(
        Modifier
            .fillMaxHeight()
            .wrapContentWidth(Alignment.Start, unbounded = true)
            .width((plan.endX + stop).dp)
            .graphicsLayer {
                translationX = -scroll.value.dp.toPx()
                clip = false
            }
    ) {
        for (block in near) {
            key(block.index) {
                val label =
                    remember(plan, block.index, offset, viewport, labeler) {
                        GuideLayout.label(
                            plan,
                            block.index,
                            offset,
                            viewport,
                            actions::clock,
                            labeler::fits
                        )?.let { it.copy(titleLines = minOf(it.titleLines, labeler.titleLines)) }
                    }
                GuideBlockView(queue, block, label, state, actions, focusers)
            }
        }
        // The marker is drawn where the scroll is now: it fades in once it is whole, goes at once
        // before an edge would cut it, and stays at the left edge after its row has ended.
        val isWhole by remember(plan, viewport, stop, scroll) {
            derivedStateOf { GuideLayout.markerX(plan, scroll.value, viewport, stop) != null }
        }
        val shown by animateFloatAsState(
            if (isWhole) 1f else 0f,
            if (isWhole) tween(MARKER_FADE_MS) else snap(),
            label = "marker"
        )
        if (isWhole || GuideLayout.markerX(plan, offset, viewport, stop) != null) {
            GuideStop(
                row,
                actions.clock(plan.endMs),
                Modifier
                    .offset(x = plan.endX.dp)
                    .width(stop.dp)
                    .fillMaxHeight()
                    .graphicsLayer {
                        val x = GuideLayout.markerX(plan, scroll.value, viewport, stop)
                        alpha = if (x == null) 0f else shown
                        translationX = ((x ?: plan.endX) - plan.endX).dp.toPx()
                    }
            )
        }
    }
}

@Composable
private fun GuideBlockView(
    queue: GuideQueue,
    block: GuideBlock,
    label: BlockLabel?,
    state: GuideState,
    actions: GuideActions,
    focusers: GuideFocusers
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val place = GuideFocus.Block(queue.id, block.index)
    val focus = remember { mutableStateOf(false) }
    val isFocused by focus
    val item = block.item
    val width = (block.x1 - block.x0 - GuideLayout.GAP).dp
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.04f else 1f,
        animationSpec = tween(MARKER_FADE_MS),
        label = "blockScale"
    )
    GuidePlaceEffect(place, focusers)
    Box(
        Modifier
            .offset(x = block.x0.dp)
            .width(width)
            .fillMaxHeight()
            .zIndex(if (isFocused) 1f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                clip = false
            }
            .shadow(if (isFocused) 14.dp else 0.dp, BlockShape, clip = false)
            .guidePlace(place, state, focusers, focus) { actions.play(queue.id, block.index) }
            .semantics(mergeDescendants = true) {
                contentDescription =
                    GuideText.spoken(item) + ". " + actions.clock(block.startMs) + " to " +
                    actions.clock(block.endMs) + ". " + GuideText.place(block.index) + ". " +
                    queue.title
            }
            .clip(BlockShape)
            .background(if (isFocused) colors.surfaceVariant else colors.surface)
            .ring(isFocused, colors.border)
    ) {
        val artWidth = minOf(width, GuideSize.BlockArtMax)
        Box(Modifier.matchParentSize()) {
            GuideArtImage(
                item.art.forBlock(item.isEpisode),
                artWidth,
                GuideSize.Row,
                actions,
                Modifier.matchParentSize()
            )
            val scrim = colors.background
            Box(
                Modifier.matchParentSize().background(
                    Brush.horizontalGradient(
                        0f to scrim.copy(alpha = if (isFocused) 0.82f else 0.92f),
                        0.60f to scrim.copy(alpha = if (isFocused) 0.35f else 0.55f),
                        1f to scrim.copy(alpha = if (isFocused) 0f else 0.25f)
                    )
                )
            )
        }
        if (label != null) {
            Column(
                Modifier.padding(start = 8.dp + label.inset.dp, end = 6.dp, top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    label.title,
                    style = type.titleLarge,
                    color = colors.onBackground,
                    maxLines = label.titleLines,
                    overflow = TextOverflow.Ellipsis
                )
                if (label.detail.isNotEmpty()) {
                    Text(
                        label.detail,
                        style = type.bodyMedium,
                        color = if (isFocused) colors.onBackground else colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        if (item.offsetMs > 0 && item.durationMs > 0) {
            val watched = (item.offsetMs.toFloat() / item.durationMs).coerceIn(0f, 1f)
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth(watched)
                    .height(4.dp)
                    .background(colors.secondary)
            )
        }
    }
}

/** A row without blocks: loading, failed, empty, or the saved copy. One focusable cell. */
@Composable
private fun GuideMessage(
    queue: GuideQueue,
    cell: GuideCell,
    state: GuideState,
    actions: GuideActions,
    focusers: GuideFocusers
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val place = GuideFocus.Block(queue.id, 0)
    val focus = remember { mutableStateOf(false) }
    val isFocused by focus
    val (title, detail, icon) =
        when (cell) {
            GuideCell.Loading -> Triple("Reading this queue…", "", 0)

            GuideCell.Saved ->
                Triple("Reconnect to QueuePilot to see what plays next", "", R.drawable.lucide_info)

            is GuideCell.Failed -> Triple(cell.message, "", R.drawable.lucide_info)

            is GuideCell.Loaded -> {
                val marker = GuideText.marker(cell.row, "")
                Triple(marker.title, marker.detail, R.drawable.lucide_circle_stop)
            }
        }
    GuidePlaceEffect(place, focusers)
    Row(
        Modifier
            .fillMaxSize()
            .padding(end = GuideLayout.GAP.dp)
            .guidePlace(place, state, focusers, focus) { actions.play(queue.id, 0) }
            .semantics(mergeDescendants = true) {
                contentDescription = listOf(queue.title, title, detail)
                    .filter { it.isNotBlank() }
                    .joinToString(". ")
            }
            .clip(BlockShape)
            .background(
                if (isFocused) colors.surfaceVariant else colors.surface.copy(alpha = 0.5f)
            )
            // Its own edge, which stays when the Now line scrolls away.
            .drawBehind { drawRect(colors.borderVariant, size = Size(3.dp.toPx(), size.height)) }
            .ring(isFocused, colors.border)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != 0) {
            Icon(painterResource(icon), null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
            Spacer(Modifier.width(10.dp))
        }
        Column {
            Text(
                title,
                style = if (cell == GuideCell.Loading) type.bodyLarge else type.titleMedium,
                color = if (cell ==
                    GuideCell.Loading
                ) {
                    colors.onSurfaceVariant
                } else {
                    colors.onBackground
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (detail.isNotEmpty()) {
                Text(detail, style = type.bodyMedium, color = colors.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}
