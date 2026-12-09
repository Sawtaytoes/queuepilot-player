package dev.queuepilot.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import kotlinx.coroutines.delay

/** What the top of Home describes: the focused block, or the first block of a focused row. */
internal data class GuideShown(
    val queue: GuideQueue,
    val row: GuideRow,
    val plan: GuidePlan,
    val index: Int
) {
    val block: GuideBlock get() = plan.blocks[index]
}

internal fun GuideState.shown(): GuideShown? {
    val (id, index) =
        when (val place = focus) {
            is GuideFocus.Block -> place.id to place.index
            is GuideFocus.Head -> place.id to 0
            else -> (queues.firstOrNull()?.id ?: return null) to 0
        }
    val queue = queue(id) ?: return null
    val row = (cell(id) as? GuideCell.Loaded)?.row ?: return null
    val plan = plan(id) ?: return null
    return GuideShown(queue, row, plan, index.coerceIn(0, plan.blocks.lastIndex))
}

/** The pictures crop around the upper third, where faces usually are. */
internal val UpperThird = BiasAlignment(0f, -0.33f)

/** A picture from the media server at its view size, or nothing until it loads. */
@Composable
internal fun GuideArtImage(
    thumb: String,
    width: Dp,
    height: Dp,
    actions: GuideActions,
    modifier: Modifier = Modifier,
    delayMs: Long = 0
) {
    var image by remember(thumb) { mutableStateOf<ImageBitmap?>(null) }
    val density = LocalDensity.current
    val pixels = with(density) { width.roundToPx() to height.roundToPx() }
    LaunchedEffect(thumb, pixels) {
        if (delayMs > 0) delay(delayMs)
        actions.art(thumb, pixels.first, pixels.second) { image = it }
    }
    image?.let {
        Image(
            it,
            contentDescription = null,
            modifier = modifier,
            contentScale = ContentScale.Crop,
            alignment = UpperThird
        )
    }
}

/** The focused title's backdrop at the top right, faded into the page. */
@Composable
internal fun GuideBackdrop(
    state: GuideState,
    actions: GuideActions,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val thumb = state.shown()?.block?.item?.art?.forBackdrop().orEmpty()
    BoxWithConstraints(modifier.fillMaxWidth(BACKDROP_SHARE).height(BACKDROP_HEIGHT)) {
        GuideArtImage(
            thumb,
            maxWidth,
            maxHeight,
            actions,
            Modifier.matchParentSize().graphicsLayer { alpha = BACKDROP_ALPHA },
            delayMs = BACKDROP_DELAY_MS
        )
        Box(
            Modifier.matchParentSize().background(
                Brush.horizontalGradient(
                    0f to colors.background,
                    0.4f to colors.background.copy(alpha = 0.55f),
                    1f to colors.background.copy(alpha = 0f)
                )
            )
        )
        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(
                    0.55f to colors.background.copy(alpha = 0f),
                    1f to colors.background
                )
            )
        )
    }
}

/** The focused title: whose queue, its name, its line, and when it plays; the clock beside. */
@Composable
internal fun GuideHero(state: GuideState, actions: GuideActions, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val shown = state.shown()
    Box(modifier) {
        Column(
            Modifier.align(Alignment.TopEnd).padding(top = 18.dp),
            horizontalAlignment = Alignment.End
        ) {
            Text(
                actions.clock(state.nowMs),
                style = type.headlineSmall,
                color = colors.onBackground
            )
            Text(actions.day(state.nowMs), style = type.bodyMedium, color = colors.onSurfaceVariant)
        }
        if (shown == null) return@Box
        val item = shown.block.item
        val isLast = shown.index == shown.plan.blocks.lastIndex
        Column(Modifier.padding(top = 16.dp, end = 200.dp)) {
            Text(
                listOf(shown.queue.title, shown.queue.audience, GuideText.place(shown.index))
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
                    .uppercase(LocalConfiguration.current.locales[0]),
                style = type.bodyMedium,
                color = colors.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                item.name,
                style = type.displayMedium,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val line = GuideText.itemLine(item)
            if (line.isNotEmpty()) {
                Text(line, style = type.bodyLarge, color = colors.onBackground, maxLines = 1)
            }
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painterResource(R.drawable.lucide_clock),
                    null,
                    Modifier.size(18.dp),
                    tint = colors.onBackground
                )
                Spacer(Modifier.width(6.dp))
                val left =
                    if (item.offsetMs > 0) " · ${GuideText.length(item.remainingMs)} left" else ""
                Text(
                    actions.clock(shown.block.startMs) + " → " + actions.clock(shown.block.endMs) +
                        " · " + GuideText.length(item.durationMs) + left,
                    style = type.titleMedium,
                    color = colors.onBackground,
                    maxLines = 1
                )
                if (isLast && GuideText.stopsAfterLast(shown.row)) {
                    Spacer(Modifier.width(10.dp))
                    Icon(
                        painterResource(R.drawable.lucide_circle_stop),
                        null,
                        Modifier.size(18.dp),
                        tint = colors.onBackground
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Then stops", style = type.titleMedium, color = colors.onBackground)
                }
            }
        }
    }
}

/** Faces for a list of people: up to three, then a "+N" disc; a letter where no photo is. */
@Composable
internal fun GuideFaces(
    people: GuidePeople,
    state: GuideState,
    size: Dp,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(-size / 4)) {
        for (id in people.ids.take(MAX_FACES)) {
            Box(Modifier.border(BorderStroke(1.dp, colors.background), CircleShape)) {
                Face(state.names[id] ?: id, state.faces[id], size)
            }
        }
        val more = people.ids.size - MAX_FACES
        if (more > 0) {
            Box(
                Modifier
                    .size(size)
                    .background(colors.surfaceVariant, CircleShape)
                    .border(BorderStroke(1.dp, colors.borderVariant), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "+$more",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onBackground
                )
            }
        }
    }
}

/** A list of person ids, wrapped so Compose can skip a row whose people did not change. */
@androidx.compose.runtime.Immutable
internal data class GuidePeople(val ids: List<String>)

/** "Watching [faces] Everyone Change": OK opens Who's watching. */
@Composable
internal fun WatchingControl(
    state: GuideState,
    actions: GuideActions,
    focusers: GuideFocusers,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val focus = remember { mutableStateOf(false) }
    val isFocused by focus
    val shape = RoundedCornerShape(TvTheme.RADIUS_FULL.dp)
    val watching = state.watching
    GuidePlaceEffect(GuideFocus.Watch, focusers)
    Row(
        modifier
            .height(34.dp)
            .guidePlace(GuideFocus.Watch, state, focusers, focus) { actions.changePeople() }
            .semantics(mergeDescendants = true) {
                contentDescription = "Watching, ${watching.label}. Change people"
            }
            .background(
                if (isFocused) colors.surfaceVariant else colors.background.copy(alpha = 0.7f),
                shape
            )
            .border(
                BorderStroke(
                    if (isFocused) TvTheme.FOCUS_RING_WIDTH.dp else 1.dp,
                    if (isFocused) colors.border else colors.borderVariant
                ),
                shape
            )
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text("WATCHING", style = type.bodyMedium, color = colors.onSurfaceVariant, maxLines = 1)
        if (watching.isEveryone) {
            Icon(
                painterResource(R.drawable.lucide_users),
                null,
                Modifier.size(18.dp),
                tint = colors.onBackground
            )
        } else {
            GuideFaces(GuidePeople(watching.people.map { it.id }), state, 20.dp)
        }
        Text(
            watching.label,
            style = type.bodyMedium,
            color = colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        Text("Change", style = type.bodyMedium, color = colors.secondary, maxLines = 1)
    }
}

/** The time ruler over the rows: Now, then each half hour, scrolled with the rows. */
@Composable
internal fun GuideRuler(
    state: GuideState,
    actions: GuideActions,
    scroll: GuideScroll,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val now = state.nowMs
    val reach = maxOf(state.viewport * 3, state.offset + state.viewport * 2)
    val first = (now / HALF_HOUR + 1) * HALF_HOUR
    val ticks = generateSequence(first) { it + HALF_HOUR }
        .takeWhile { GuideLayout.widthOf(it - now) < reach }
        // A half hour just after Now would sit under the Now mark.
        .filter { GuideLayout.widthOf(it - now) >= TICK_CLEAR }
        .toList()
    Box(modifier.clipToBounds()) {
        Box(
            Modifier
                .fillMaxHeight()
                .wrapContentWidth(Alignment.Start, unbounded = true)
                .width(reach.dp)
                .graphicsLayer { translationX = -scroll.value.dp.toPx() }
        ) {
            Text(
                "Now",
                style = type.bodyMedium,
                color = colors.onPrimary,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .background(colors.primary, RoundedCornerShape(TvTheme.RADIUS_FULL.dp))
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            )
            for (tick in ticks) {
                val x = GuideLayout.widthOf(tick - now)
                Row(
                    Modifier.align(Alignment.CenterStart).offset(x = x.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.width(1.dp).height(18.dp).background(colors.borderVariant))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        actions.clock(tick),
                        style = type.bodyMedium,
                        color = colors.onSurfaceVariant
                    )
                }
            }
        }
    }
}

private const val MAX_FACES = 3
private const val HALF_HOUR = 30 * 60_000L
private const val TICK_CLEAR = 72f
private const val BACKDROP_SHARE = 0.62f
private val BACKDROP_HEIGHT = 250.dp
private const val BACKDROP_ALPHA = 0.85f
private const val BACKDROP_DELAY_MS = 150L
