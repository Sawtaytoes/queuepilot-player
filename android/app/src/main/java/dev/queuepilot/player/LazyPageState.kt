package dev.queuepilot.player

import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInRoot
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * A focusable card on a [LazyPage]. [id] is its own for as long as the page shows it, [spoken] is
 * its accessibility name, and [open] is what OK does.
 */
@Stable
internal class PageCard(
    val id: Int,
    val spoken: String,
    val open: () -> Unit,
    val face: @Composable (modifier: Modifier, isFocused: () -> Boolean) -> Unit
)

/** A card that is composed now: its focus, and where it is. */
@Stable
internal class DrawnCard {
    val requester = FocusRequester()
    var isFocused by mutableStateOf(false)
    var at: LayoutCoordinates? = null
    var height = 0
}

/** One line of a [LazyPage] below its header; [key] is its own on the page. */
@Stable
internal sealed interface PageRow {
    val key: String

    /** Cards side by side; [gapBelow] is in dp. */
    class Cards(override val key: String, val cards: List<PageCard>, val gapBelow: Int) : PageRow

    /** Something that takes no focus, such as a heading. */
    class Block(override val key: String, val face: @Composable () -> Unit) : PageRow
}

/**
 * What a [LazyPage] shows, which card has focus, and how far it is scrolled. A row exists only
 * while it is near the screen, so [focus] first scrolls the row in and then gives its card focus.
 */
@Stable
internal class LazyPageState(private val moved: (PageCard) -> Unit) {
    val list = LazyListState()
    var rows by mutableStateOf(emptyList<PageRow>())
        private set

    /** The header's height in pixels: the list's first item leaves this much room for it. */
    var headerHeight by mutableIntStateOf(0)

    private val focus = CardFocus()

    /** The card that has focus, or has it again when focus returns to the cards. */
    val target: Int? get() = focus.target

    var sizes: List<Int> = emptyList()
        private set
    private var places = emptyMap<Int, PagePlace>()
    private val drawn = HashMap<Int, DrawnCard>()
    private var scope: CoroutineScope? = null
    private var scrolling: Job? = null
    private var waiting: Job? = null

    val firstRow: PageRow.Cards?
        get() = rows.firstOrNull { it is PageRow.Cards } as PageRow.Cards?

    /** Whether the list was laid out with these [rows]; new rows are laid out on the next frame. */
    private val isLaidOut: Boolean get() = list.layoutInfo.totalItemsCount == rows.size + 1
    private val height: Int get() = list.layoutInfo.viewportEndOffset

    fun show(rows: List<PageRow>) {
        this.rows = rows
        sizes = rows.map { (it as? PageRow.Cards)?.cards?.size ?: 0 }
        places = buildMap {
            rows.forEachIndexed { row, line ->
                (line as? PageRow.Cards)?.cards?.forEachIndexed { column, card ->
                    put(card.id, PagePlace(row, column))
                }
            }
        }
        focus.keepIf(places::containsKey)
    }

    /**
     * Adds rows under the header, and keeps the rows on screen where they are, or the header
     * when it has the focus ([isHeaderFocused]).
     */
    fun showAbove(added: List<PageRow>, isHeaderFocused: Boolean) {
        val anchor = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index > 0 }
        show(added + rows)
        val index = PageNav.anchorAfter(anchor?.index, added.size, isHeaderFocused) ?: return
        list.requestScrollToItem(index, -(anchor?.offset ?: 0))
        // That stops a scroll in progress, so the focused card finishes its own.
        if (focus.focused != null) await()
    }

    /** The card that an arrow key starts from ([CardFocus.start]). */
    fun keyStart(): Int? = focus.start { rect(it) != null }

    fun place(id: Int?): PagePlace? = places[id]

    fun cardAt(place: PagePlace): PageCard? =
        (rows.getOrNull(place.row) as? PageRow.Cards)?.cards?.getOrNull(place.column)

    fun card(id: Int?): PageCard? = place(id)?.let(::cardAt)

    /** The cards on screen and their rectangles on the page. */
    fun visibleCards(): List<Pair<PageCard, PageRect>> {
        if (!isLaidOut) return emptyList()
        return list.layoutInfo.visibleItemsInfo.flatMap { item ->
            (rows.getOrNull(item.index - 1) as? PageRow.Cards)?.cards.orEmpty()
        }.mapNotNull { card -> rect(card.id)?.let { card to it } }
    }

    /** Where a drawn card is on the page, also when a part of it is off the screen. */
    fun rect(id: Int): PageRect? {
        val at = drawn[id]?.at?.takeIf { it.isAttached } ?: return null
        val (top, bottom) = span(id) ?: return null
        val left = at.positionInRoot().x.roundToInt()
        return PageRect(left, top, left + at.size.width, bottom)
    }

    /** A card's top and bottom on the page; the list knows a row's place at once after a scroll. */
    private fun span(id: Int): Pair<Int, Int>? {
        val index = (place(id) ?: return null).row + 1
        val row = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index } ?: return null
        val height = drawn[id]?.height?.takeIf { it > 0 } ?: row.size
        return row.offset to row.offset + height
    }

    /** The header's top on the page; it is above the screen's top once the page is scrolled. */
    fun headerTop(): Int {
        val first = list.layoutInfo.visibleItemsInfo.firstOrNull() ?: return 0
        return if (first.index == 0) first.offset else -headerHeight
    }

    /** Scrolls until at least the header's last pixel is on the screen; false from far away. */
    fun bringHeaderNear(): Boolean {
        stopScroll()
        return isLaidOut && bringNear(0)
    }

    /** Shows the part of the header from [top] to [bottom], from however far down the page. */
    fun revealHeader(top: Int, bottom: Int, isQuick: Boolean) {
        stopWaiting()
        if (bringHeaderNear()) {
            val from = headerTop()
            scrollBy(PageNav.reveal(from + top, from + bottom, height), isQuick)
        } else if (height > 0) {
            list.requestScrollToItem(0, PageNav.reveal(top, bottom, height))
        }
    }

    /**
     * Gives card [id] focus and scrolls it into view: in one step while a key is held
     * ([isQuick]), as Android's ScrollView does, else as a short movement. When the card's row
     * is not laid out yet, focus follows on a later frame. False when the page has no such card.
     */
    fun focus(id: Int, isQuick: Boolean): Boolean {
        val place = place(id) ?: return false
        focus.aim(id)
        stopScroll()
        if (!isLaidOut || !bringNear(place.row + 1) || !request(id)) {
            await()
            return true
        }
        focus.stopWaiting()
        settle(id, isQuick)
        return true
    }

    private fun stopScroll() {
        scrolling?.cancel()
        scrolling = null
    }

    /** Scrolls the least that lays out the row at [index], when it is near the screen. */
    private fun bringNear(index: Int): Boolean {
        repeat(NEAR_STEPS) {
            val visible = list.layoutInfo.visibleItemsInfo
            if (visible.any { it.index == index }) return true
            val first = visible.firstOrNull() ?: return false
            val last = visible.last()
            val step =
                if (index > last.index) last.offset + last.size - height + 1 else first.offset - 1
            if (list.dispatchRawDelta(step.toFloat()) == 0f) return false
        }
        return false
    }

    private fun request(id: Int): Boolean {
        val requester = drawn[id]?.requester ?: return false
        return runCatching { requester.requestFocus(FocusDirection.Enter) }.getOrDefault(false)
    }

    private fun settle(id: Int, isQuick: Boolean) {
        val (top, bottom) = span(id) ?: return
        scrollBy(PageNav.reveal(top, bottom, height), isQuick)
    }

    /** Scrolls the page down by [distance] pixels, or up when it is negative. */
    fun scrollBy(distance: Int, isQuick: Boolean) {
        stopScroll()
        val scope = scope
        when {
            distance == 0 -> Unit

            isQuick || scope == null -> list.dispatchRawDelta(distance.toFloat())

            else ->
                scrolling =
                    scope.launch { list.animateScrollBy(distance.toFloat(), tween(SCROLL_MS)) }
        }
    }

    fun scrollToTop() {
        stopScroll()
        focus.stopWaiting()
        list.requestScrollToItem(0)
    }

    /** Half a screen at most, which is how far a key scrolls where there is nothing to focus. */
    val longestStep: Int get() = height / 2

    /** The page is composed: a focus asked for before now can be given. */
    fun start(scope: CoroutineScope) {
        this.scope = scope
        if (focus.isWaiting) await()
    }

    /** Gives [target] focus as soon as its row can be laid out. */
    private fun await() {
        focus.startWaiting()
        waiting?.cancel()
        waiting =
            scope?.launch {
                repeat(WAIT_FRAMES) {
                    withFrameNanos { }
                    if (!focus.isWaiting) return@launch
                    // A page forgets a target that it no longer has, and then waits for none.
                    val id = target ?: return@launch
                    val index = (place(id) ?: return@launch).row + 1
                    if (!isLaidOut) return@repeat
                    if (!bringNear(index)) {
                        // Far away: the row's first pixel at the bottom of the screen, so it then
                        // rises into view as it does when focus comes from above.
                        list.requestScrollToItem(index, 1 - height)
                    } else if (request(id)) {
                        focus.stopWaiting()
                        settle(id, isQuick = true)
                        return@launch
                    }
                }
                focus.giveUp()
            }
    }

    /** Focus comes to the cards from elsewhere: the last focused card takes it. */
    fun enter(): Boolean {
        val id = target ?: firstRow?.cards?.firstOrNull()?.id ?: return false
        focus.aim(id)
        return request(id)
    }

    /** A viewer's own move elsewhere ends the wait for a card. */
    fun stopWaiting() = focus.stopWaiting()

    /** Makes [id] the card that focus comes to, without moving focus now. */
    fun aim(id: Int) = focus.aim(id)

    fun attach(id: Int, card: DrawnCard) {
        drawn[id] = card
    }

    fun detach(id: Int, card: DrawnCard) {
        // A card that came back in another row is here already, and stays.
        if (drawn.remove(id, card) && card.isFocused) focus.lost(id)
    }

    fun focusChanged(card: PageCard, isFocused: Boolean) {
        if (!isFocused) {
            focus.lost(card.id)
        } else if (focus.gained(card.id)) {
            moved(card)
        }
    }

    private companion object {
        /** Android's ScrollView moves for 250 ms. */
        const val SCROLL_MS = 250

        /** A row this many scroll steps away or fewer is reached in one key press. */
        const val NEAR_STEPS = 6

        /** About two seconds of frames for a row to be laid out. */
        const val WAIT_FRAMES = 120
    }
}
