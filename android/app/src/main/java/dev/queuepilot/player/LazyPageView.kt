package dev.queuepilot.player

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.semantics.SemanticsConfiguration
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.awaitCancellation

/** A page's sides and its room at the bottom, in dp, as [MainActivity.shell] pads a View page. */
internal object PageSize {
    const val START = 36
    const val END = 32
    const val BOTTOM = 36

    /** Between two cards in a row ([MainActivity.itemWidth]). */
    const val CARD_GAP = 14
}

/** [LazyPageState] does all the scrolling, so taking focus does not scroll by itself as well. */
@OptIn(ExperimentalFoundationApi::class)
private val NoScrollOnFocus =
    object : BringIntoViewSpec {
        override fun calculateScrollDistance(
            offset: Float,
            size: Float,
            containerSize: Float
        ): Float = 0f
    }

/**
 * The scrolling part of a [LazyPage]: room for its header, whose top is told to [onHeaderPlace]
 * (null once it is off the screen), and then the rows near the screen.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LazyPageRows(
    state: LazyPageState,
    onHeaderPlace: (Int?) -> Unit,
    modifier: Modifier = Modifier
) {
    CompositionLocalProvider(LocalBringIntoViewSpec provides NoScrollOnFocus) {
        LazyColumn(
            state = state.list,
            contentPadding = PaddingValues(bottom = PageSize.BOTTOM.dp),
            modifier =
                modifier
                    .fillMaxSize()
                    .focusProperties { onEnter = { state.enter() } }
                    .focusGroup()
        ) {
            item(key = HEADER, contentType = HEADER) {
                HeaderRoom(state, onHeaderPlace)
            }
            items(state.rows, key = { it.key }, contentType = { it::class }) { row ->
                when (row) {
                    is PageRow.Cards -> CardRow(row, state)

                    is PageRow.Block ->
                        Box(
                            Modifier.fillMaxWidth()
                                .padding(start = PageSize.START.dp, end = PageSize.END.dp)
                        ) { row.face() }
                }
            }
        }
    }
    LaunchedEffect(state) {
        state.start(this)
        awaitCancellation()
    }
}

@Composable
private fun HeaderRoom(state: LazyPageState, onPlace: (Int?) -> Unit) {
    Spacer(
        Modifier
            .fillMaxWidth()
            .onPlaced { onPlace(it.positionInParent().y.roundToInt()) }
            .layout { measurable, constraints ->
                val height = state.headerHeight
                val room =
                    measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                layout(room.width, height) { room.place(0, 0) }
            }
    )
    val leave by rememberUpdatedState(onPlace)
    DisposableEffect(state) { onDispose { leave(null) } }
}

@Composable
private fun CardRow(row: PageRow.Cards, state: LazyPageState) {
    // A focused card's shadow also falls on the row below, which is drawn later.
    var isRaised by remember { mutableStateOf(false) }
    Row(
        Modifier
            .drawnLast { isRaised }
            .onFocusChanged { isRaised = it.hasFocus }
            .padding(
                start = PageSize.START.dp,
                end = if (row.cards.size == 1) PageSize.END.dp else 0.dp,
                bottom = row.gapBelow.dp
            ),
        horizontalArrangement = Arrangement.spacedBy(PageSize.CARD_GAP.dp)
    ) {
        for (card in row.cards) {
            key(card.id) { FocusableCard(card, state) }
        }
    }
}

@Composable
private fun FocusableCard(card: PageCard, state: LazyPageState) {
    val drawn = remember { DrawnCard() }
    // [DrawnCard.isFocused] is read while the card is drawn, so a move of the focus draws two
    // cards again and composes none.
    val isFocused = remember { { drawn.isFocused } }
    val modifier =
        remember(card) {
            Modifier
                .speaksItself(card.spoken)
                .drawnLast(isFocused)
                .onPlaced { drawn.at = it }
                .onSizeChanged { drawn.height = it.height }
                .focusRequester(drawn.requester)
                .onFocusChanged {
                    if (it.isFocused != drawn.isFocused) {
                        drawn.isFocused = it.isFocused
                        state.focusChanged(card, it.isFocused)
                    }
                }
                .clickable(interactionSource = null, indication = null, onClick = card.open)
        }
    DisposableEffect(card.id, state) {
        state.attach(card.id, drawn)
        onDispose { state.detach(card.id, drawn) }
    }
    card.face(modifier, isFocused)
}

/** Placed before a click modifier: the description is on the card, which also has the focus. */
private fun Modifier.speaksItself(spoken: String): Modifier = semantics { speakItself(spoken) }

/**
 * Gives a clickable node its own description, as a View card has it. Compose lets a clickable
 * node speak for its content, and then reports the description on an extra child and none on the
 * node itself. The words on a card are not spoken ([ViewText]), so the card merges nothing.
 */
internal fun SemanticsPropertyReceiver.speakItself(spoken: String) {
    contentDescription = spoken
    (this as? SemanticsConfiguration)?.isMergingSemanticsOfDescendants = false
}

/** Draws this after its neighbors while [isOnTop], as a raised View is; nothing is composed. */
private fun Modifier.drawnLast(isOnTop: () -> Boolean): Modifier = layout { measurable, bounds ->
    val placeable = measurable.measure(bounds)
    layout(placeable.width, placeable.height) {
        placeable.place(0, 0, zIndex = if (isOnTop()) 1f else 0f)
    }
}

private const val HEADER = "header"
