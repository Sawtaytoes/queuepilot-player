package dev.queuepilot.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

/** What the guide screen asks of the app. */
internal interface GuideActions {
    /** Opens Who's watching. */
    fun changePeople()

    /** OK on block [index] of a row: the first starts the queue, a later one starts there. */
    fun play(id: String, index: Int)

    /** OK on a queue's name: its full queue. */
    fun openQueue(id: String)

    fun openTile(index: Int)

    /** Moves focus to the navigation rail; false when it cannot. */
    fun toRail(): Boolean

    /** The rows on screen, top to bottom, so their rows are asked for first. */
    fun visibleRows(ids: List<String>)

    fun clock(ms: Long): String

    fun day(ms: Long): String

    /** A picture at about [width] by [height] pixels, from the loader and its cache. */
    fun art(thumb: String, width: Int, height: Int, done: (ImageBitmap) -> Unit)
}

/** The guide's sizes, in dp at the 1080p baseline. */
internal object GuideSize {
    val Head = 250.dp
    val Row = 72.dp
    val RowGap = 6.dp

    /** Room for the top area's lines at a larger system font size, too. */
    val Hero = 172.dp

    /** The ruler's times; the flag lane, when there is one, is above them. */
    val Ruler = 40.dp

    /**
     * A flag is about 22 dp tall; the lane keeps room for the largest system font size. It takes
     * room only when someone has a bedtime (GuideState.flagLane): with 30 dp less for the rows,
     * moving down to the last queue and back scrolls the rows twice more.
     */
    val FlagLane = 30.dp
    val PadStart = 24.dp
    val PadEnd = 16.dp

    /** The art on a block's right end, and on a Continue card. */
    val BlockArt = 170.dp

    /** Maximum requested pixel width for full-bleed guide block artwork. */
    val BlockArtMax = 480.dp
}

/**
 * The focusable places that are composed now, each with its requester. A place keeps one
 * requester for good: when a loading row's message cell gives way to its first block, the block
 * takes the requester before the cell lets go of the place, so both count while they overlap.
 */
@Stable
internal class GuideFocusers {
    private val requesters = HashMap<GuideFocus, FocusRequester>()
    private val attached = HashMap<GuideFocus, Int>()

    fun of(place: GuideFocus): FocusRequester = requesters.getOrPut(place) { FocusRequester() }

    fun attach(place: GuideFocus) {
        attached[place] = (attached[place] ?: 0) + 1
    }

    fun detach(place: GuideFocus) {
        val count = (attached[place] ?: 0) - 1
        if (count > 0) attached[place] = count else attached.remove(place)
    }

    /** Moves the real focus to [place]; false when it is not composed or did not take focus. */
    fun request(place: GuideFocus): Boolean = place in attached &&
        runCatching { of(place).requestFocus(FocusDirection.Enter) }.getOrDefault(false)
}

/** Measures a block's words, for [GuideLayout.label]. */
@Stable
internal class GuideLabeler(
    private val measurer: TextMeasurer,
    private val title: TextStyle,
    private val detail: TextStyle,
    private val density: Density
) {
    fun fits(text: String, isTitle: Boolean, room: Float): Boolean {
        val width =
            measurer.measure(
                text,
                if (isTitle) title else detail,
                maxLines = 1,
                softWrap = false
            ).size.width
        return width <= with(density) { room.dp.toPx() }
    }

    /**
     * The lines a block's title may take: two when they and the detail line fit in a row under
     * the words' top padding (6 dp), with 1 dp between lines and 2 dp kept at the bottom, else one.
     * At a larger system font size a second title line would push the detail line out of the block.
     */
    val titleLines: Int by lazy {
        val two = measurer.measure("A\nA", title, maxLines = 2).size.height.toFloat()
        val line = measurer.measure("A", detail, maxLines = 1).size.height.toFloat()
        GuideLayout.titleLines(two, line, with(density) { (GuideSize.Row - 9.dp).toPx() })
    }
}

/**
 * Ties a focusable place to Home's focus: its requester, its spot in [state], and OK. [isFocused]
 * follows the place's own focus, which it reads when it attaches, so a place that is focused in
 * the frame it appears still draws its ring.
 */
internal fun Modifier.guidePlace(
    place: GuideFocus,
    state: GuideState,
    focusers: GuideFocusers,
    isFocused: MutableState<Boolean>,
    onClick: () -> Unit
): Modifier = this
    .focusRequester(focusers.of(place))
    .onFocusChanged {
        isFocused.value = it.isFocused
        if (it.isFocused && state.isFocusPlaced) state.focus = place
    }
    .clickable(interactionSource = null, indication = null, onClick = onClick)

/** Registers [place] while it is composed, so focus is moved only to a place that exists. */
@Composable
internal fun GuidePlaceEffect(place: GuideFocus, focusers: GuideFocusers) {
    DisposableEffect(place, focusers) {
        focusers.attach(place)
        onDispose { focusers.detach(place) }
    }
}

/**
 * The TV-guide Home. The top shows the focused title; under it, the Watching control and the
 * ruler, then one row per queue on one time scale, then Continue watching. The D-pad moves by
 * [GuideNav]; every row and the ruler share one sideways scroll, [GuideState.offset].
 */
@Composable
internal fun GuideScreen(state: GuideState, actions: GuideActions, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val focusers = remember { GuideFocusers() }
    val view = LocalView.current
    val scroll = remember { Animatable(state.offset) }
    val measurer = rememberTextMeasurer(cacheSize = 256)
    val type = MaterialTheme.typography
    val density = androidx.compose.ui.platform.LocalDensity.current
    val labeler =
        remember(measurer, type, density) {
            GuideLabeler(measurer, type.titleLarge, type.bodyMedium, density)
        }
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .background(colors.background)
            .onFocusChanged { state.hasFocus = it.hasFocus }
            .focusProperties { onEnter = { focusers.request(state.focus) } }
            .focusGroup()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val key =
                    when (event.key) {
                        Key.DirectionUp -> GuideKey.UP
                        Key.DirectionDown -> GuideKey.DOWN
                        Key.DirectionLeft -> GuideKey.LEFT
                        Key.DirectionRight -> GuideKey.RIGHT
                        else -> return@onPreviewKeyEvent false
                    }
                state.isPlaceKept = true
                val rows = state.navRows()
                when (val move = GuideNav.move(state.focus, key, rows, state.offset, state.tiles)) {
                    is GuideMove.To -> {
                        state.go(move.target)
                        true
                    }

                    // Right on a last block brings in its stop marker when the block hid it.
                    GuideMove.Stay -> {
                        if (key == GuideKey.RIGHT) state.showEnd()
                        true
                    }

                    // The cards start right of the queue names, so Android would pick a name.
                    GuideMove.Pass -> state.focus is GuideFocus.Tile && actions.toRail()
                }
            }
    ) {
        val viewport = maxWidth - GuideSize.PadStart - GuideSize.PadEnd - GuideSize.Head
        SideEffect {
            state.viewport = viewport.value
            state.stopWidth = GuideLayout.stopWidth(density.fontScale)
        }
        GuideBackdrop(state, actions, Modifier.align(Alignment.TopEnd))
        Column(Modifier.fillMaxSize()) {
            GuideHero(
                state,
                actions,
                Modifier
                    .fillMaxWidth()
                    .height(GuideSize.Hero)
                    .padding(start = GuideSize.PadStart, end = GuideSize.PadEnd + 12.dp)
            )
            Row(
                Modifier
                    .height(GuideSize.Ruler + state.flagLane)
                    .padding(start = GuideSize.PadStart, end = GuideSize.PadEnd),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Beside the times, under the flag lane.
                WatchingControl(
                    state,
                    actions,
                    focusers,
                    Modifier.padding(top = state.flagLane).width(GuideSize.Head - 12.dp)
                )
                Spacer(Modifier.width(12.dp))
                GuideRuler(state, actions, scroll, Modifier.width(viewport).fillMaxSize())
            }
            state.notice?.let { notice ->
                Text(
                    notice,
                    style = type.bodyLarge,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(
                        start = GuideSize.PadStart + GuideSize.Head,
                        top = 6.dp,
                        bottom = 6.dp
                    )
                )
            }
            LazyColumn(
                state = state.list,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding =
                    PaddingValues(
                        start = GuideSize.PadStart,
                        top = 4.dp,
                        bottom = 28.dp
                    ),
                // A block that goes on past the view runs to the screen's edge.
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(
                    GuideSize.RowGap
                )
            ) {
                items(state.queues, key = { it.id }) { queue ->
                    GuideRowView(queue, state, actions, focusers, scroll, labeler)
                }
                item(key = CONTINUE_KEY) { GuideContinue(state, actions, focusers) }
            }
        }
    }
    // Every row and the ruler follow one animated offset; the words are laid out at its target.
    LaunchedEffect(scroll) {
        snapshotFlow { state.offset }.collectLatest { scroll.animateTo(it, tween(SCROLL_MS)) }
    }
    LaunchedEffect(state) {
        snapshotFlow { state.list.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? String } }
            .distinctUntilChanged()
            .collect { keys -> actions.visibleRows(keys.filter { it != CONTINUE_KEY }) }
    }
    // The first rows take focus when they arrive, unless the viewer has moved or left for the
    // rail; a place that is gone, as after a new choice of people, falls back to the first row.
    val firstId = state.queues.firstOrNull()?.id
    LaunchedEffect(firstId, state.queues.size) {
        val focused = view.rootView.findFocus()
        val isOurs = focused == null || focused === view
        if (!isOurs) return@LaunchedEffect
        state.focus = if (state.isPlaceKept) state.nearest(state.focus) else state.firstPlace()
        state.focusAsked++
    }
    // A focused place that goes away, as when a new read shortens a row or a row fails, hands
    // focus to the nearest place left.
    LaunchedEffect(state) {
        snapshotFlow { state.focus.takeIf { !state.has(it) && state.isFocusPlaced } }
            .collect { gone ->
                val focused = view.rootView.findFocus()
                if (gone != null && (focused == null || focused === view)) {
                    state.go(state.nearest(gone))
                }
            }
    }
    LaunchedEffect(state.focusAsked) {
        val place = state.focus
        repeat(FOCUS_TRIES) {
            if (focusers.request(place)) {
                state.isFocusPlaced = true
                return@LaunchedEffect
            }
            bringIntoList(state, place)
            withFrameNanos { }
        }
        // The place did not take focus, as when its row is not composed or the screen cannot take
        // focus yet. The nearest place that can takes it, else Watching, which is always there,
        // so focus never waits for an arrow key. A viewer who has gone to the rail keeps it.
        repeat(FOCUS_WAITS) {
            val focused = view.rootView.findFocus()
            if (focused != null && focused !== view) return@LaunchedEffect
            for (fallback in listOf(state.nearest(place), state.firstPlace(), GuideFocus.Watch)) {
                if (focusers.request(fallback)) {
                    state.focus = fallback
                    state.isFocusPlaced = true
                    return@LaunchedEffect
                }
            }
            delay(FOCUS_WAIT_MS)
        }
    }
}

/** Scrolls the rows so the row of [place] is composed, so its focus can be requested. */
private suspend fun bringIntoList(state: GuideState, place: GuideFocus) {
    val index = state.rowIndex(place) ?: return
    val visible = state.list.layoutInfo.visibleItemsInfo
    val first = visible.firstOrNull() ?: return
    val last = visible.last()
    val pitch = (first.size + state.list.layoutInfo.mainAxisItemSpacing).toFloat()
    when {
        index > last.index -> state.list.animateScrollBy(pitch * (index - last.index))
        index < first.index -> state.list.animateScrollBy(-pitch * (first.index - index))
        else -> state.list.scrollToItem(index)
    }
}

/** The ruler's and rows' shared scroll, read while drawing so a scroll does not recompose. */
internal typealias GuideScroll = Animatable<Float, AnimationVector1D>

private const val CONTINUE_KEY = "\u0000continue"
private const val SCROLL_MS = 180
private const val FOCUS_TRIES = 4

/** Then a fallback place is asked for every 50 ms, for up to 5 seconds. */
private const val FOCUS_WAITS = 100
private const val FOCUS_WAIT_MS = 50L
