package dev.queuepilot.player

import android.graphics.Rect
import android.os.SystemClock
import android.view.KeyEvent
import android.view.SoundEffectConstants
import android.view.View
import android.view.ViewGroup

/**
 * The arrow keys of a [LazyPage]. Its [header] is made of views and its rows are not, and most of
 * its cards are not drawn, so Android's own focus search can neither cross between them nor count
 * rows. [PageNav] holds the rules. This class knows where everything is, and gives focus.
 */
@androidx.media3.common.util.UnstableApi
internal class LazyPageKeys(
    private val host: MainActivity,
    private val page: LazyPage,
    private val state: LazyPageState,
    private val header: ViewGroup
) {
    private var lastMoveMs = 0L

    /** Something that an arrow key can reach: where it is on the page, and how it gets focus. */
    private class Stop(val rect: PageRect, val view: View? = null, val focus: () -> Unit)

    fun onKey(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) return false
        val key = KEYS[event.keyCode] ?: return false
        val focused = page.rootView.findFocus() ?: return false
        return when {
            focused.isInside(page.rowsView) -> fromCard(key)

            focused.isInside(header) -> fromHeader(key, focused)

            else -> {
                fromOutside(key, focused)
                true
            }
        }
    }

    private fun fromCard(key: PageKey): Boolean {
        val target = state.keyStart()
        val place = state.place(target)
        if (target == null || place == null) {
            // After a tap or a swipe, the remote starts from what is on the screen.
            val seen = state.visibleCards().firstOrNull { it.second.top >= 0 } ?: return false
            moveTo(seen.first.id, key)
            return true
        }
        when (val move = PageNav.move(place, key, state.sizes)) {
            is PageMove.To -> state.cardAt(move.place)?.let { moveTo(it.id, key) }

            PageMove.End -> state.scrollBy(state.longestStep, takeQuick())

            PageMove.Leave ->
                if (key == PageKey.UP) {
                    toHeader(target)
                } else {
                    // The rail or the letter bar. The header can be nearer, and is not it.
                    state.rect(target)?.let { go(it, key, outsideStops(key, it)) }
                }
        }
        return true
    }

    private fun toHeader(from: Int) {
        if (page.isTopHeld()) return
        state.bringHeaderNear()
        val source = state.rect(from) ?: return
        if (!go(source, PageKey.UP, headerStops(PageKey.UP, source))) {
            state.scrollBy(-state.longestStep, takeQuick())
        }
    }

    private fun fromHeader(key: PageKey, focused: View): Boolean {
        if (key == PageKey.LEFT || key == PageKey.RIGHT) return false
        val source = headerRect(focused)
        val cards = if (key == PageKey.DOWN) firstCards(key) else emptyList()
        if (!go(source, key, headerStops(key, source, focused) + cards)) {
            val step = state.longestStep
            state.scrollBy(if (key == PageKey.UP) -step else step, takeQuick())
        }
        return true
    }

    /**
     * From the rail or the letter bar. Up and Down stay in it. Left and Right go to the page,
     * though not to what is off the screen: from far down a page, the header is above it, and a
     * row in the header can have cards past the screen's side.
     */
    private fun fromOutside(key: PageKey, focused: View) {
        val source = rectIn(host.shellRoot, focused).also {
            host.shellRoot.offsetRectIntoDescendantCoords(page, it)
        }.toPage()
        val outside = outsideStops(key, source, focused)
        if (key == PageKey.UP || key == PageKey.DOWN) {
            val side = sideOf(focused)
            go(source, key, outside.filter { sideOf(it.view) === side })
            return
        }
        val shown = (headerStops(key, source) + visibleCards(key)).filter {
            PageNav.isOnScreen(it.rect, page.width, page.height)
        }
        // Straight across to the page; past it only when the page has nothing there.
        if (!go(source, key, shown)) go(source, key, outside)
    }

    /** Gives focus to the nearest of [stops]; false when none is in that direction. */
    private fun go(source: PageRect, key: PageKey, stops: List<Stop>): Boolean {
        val next = PageNav.nearest(source, key, stops.map { it.rect })
        stops.getOrNull(next)?.focus?.invoke()
        return next >= 0
    }

    private fun moveTo(id: Int, key: PageKey) {
        page.playSoundEffect(
            SoundEffectConstants.getContantForFocusDirection(DIRECTIONS.getValue(key))
        )
        state.focus(id, takeQuick())
    }

    private fun visibleCards(key: PageKey): List<Stop> =
        state.visibleCards().map { (card, rect) -> Stop(rect) { moveTo(card.id, key) } }

    /** The first row's cards; below the header when they are not laid out. */
    private fun firstCards(key: PageKey): List<Stop> {
        val cards = state.firstRow?.cards.orEmpty()
        val drawn = cards.mapNotNull { card ->
            state.rect(card.id)?.let { Stop(it) { moveTo(card.id, key) } }
        }
        if (drawn.isNotEmpty() || cards.isEmpty()) return drawn
        val top = state.headerTop() + header.height
        val below = PageRect(0, top, page.width, top + page.height)
        return listOf(Stop(below) { moveTo(cards.first().id, key) })
    }

    private fun headerStops(key: PageKey, source: PageRect, except: View? = null): List<Stop> =
        header.getFocusables(DIRECTIONS.getValue(key)).filter { it !== except }
            .map { view -> Stop(headerRect(view)) { give(view, key, source) } }

    /** The rail's entries and the letters of the bar. */
    private fun outsideStops(key: PageKey, source: PageRect, except: View? = null): List<Stop> {
        val root = host.shellRoot
        return root.getFocusables(DIRECTIONS.getValue(key))
            .filter { it !== except && !it.isInside(page) }
            .map { view ->
                val rect = rectIn(root, view)
                root.offsetRectIntoDescendantCoords(page, rect)
                Stop(rect.toPage(), view) { give(view, key, source) }
            }
    }

    /** What holds [view] beside the page: the rail or the letter bar. */
    private fun sideOf(view: View?): View? =
        generateSequence(view) { it.parent as? View }.firstOrNull { it.parent === host.shellRoot }

    /** Where a header view is on the page, also when the header is above the screen. */
    private fun headerRect(view: View): PageRect =
        rectIn(header, view).apply { offset(0, state.headerTop()) }.toPage()

    private fun give(view: View, key: PageKey, source: PageRect) {
        val rect = Rect(source.left, source.top, source.right, source.bottom)
        val isInHeader = view.isInside(header)
        if (isInHeader) {
            rect.offset(0, -state.headerTop())
            header.offsetRectIntoDescendantCoords(view, rect)
        } else {
            host.shellRoot.offsetDescendantRectToMyCoords(page, rect)
            host.shellRoot.offsetRectIntoDescendantCoords(view, rect)
        }
        val direction = DIRECTIONS.getValue(key)
        if (!view.requestFocus(direction, rect)) return
        state.stopWaiting()
        page.playSoundEffect(SoundEffectConstants.getContantForFocusDirection(direction))
    }

    /** Whether this move follows the last one at once, as while a key is held. */
    fun takeQuick(): Boolean {
        val now = SystemClock.uptimeMillis()
        return (now - lastMoveMs < QUICK_MS).also { lastMoveMs = now }
    }

    private companion object {
        /** Two moves closer than this scroll in one step (ScrollView.ANIMATED_SCROLL_GAP). */
        const val QUICK_MS = 250L

        val KEYS =
            mapOf(
                KeyEvent.KEYCODE_DPAD_UP to PageKey.UP,
                KeyEvent.KEYCODE_DPAD_DOWN to PageKey.DOWN,
                KeyEvent.KEYCODE_DPAD_LEFT to PageKey.LEFT,
                KeyEvent.KEYCODE_DPAD_RIGHT to PageKey.RIGHT
            )
        val DIRECTIONS =
            mapOf(
                PageKey.UP to View.FOCUS_UP,
                PageKey.DOWN to View.FOCUS_DOWN,
                PageKey.LEFT to View.FOCUS_LEFT,
                PageKey.RIGHT to View.FOCUS_RIGHT
            )
    }
}

internal fun View.isInside(parent: View): Boolean =
    generateSequence(this) { it.parent as? View }.any { it === parent }

/** A view's rectangle in one of its parents, which a transform does not change. */
internal fun rectIn(parent: ViewGroup, view: View): Rect = Rect().also {
    view.getDrawingRect(it)
    parent.offsetDescendantRectToMyCoords(view, it)
}

private fun Rect.toPage() = PageRect(left, top, right, bottom)
