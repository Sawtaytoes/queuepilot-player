package dev.queuepilot.player

import android.annotation.SuppressLint
import android.graphics.Rect
import android.view.FocusFinder
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SoundEffectConstants
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.ComposeView
import java.util.function.IntConsumer
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A scrolling page that holds only the cards near the screen: a library's posters, or a queue's
 * items. The rows are a lazy Compose list ([LazyPageState]). The page's heading, tools, and other
 * views above the rows stay Android views in one [header], which scrolls with the list.
 *
 * The page moves focus itself ([PageNav]): the header is made of views and the rows are not, and
 * a held key must never land on a card that is only drawn near the right one.
 */
@androidx.media3.common.util.UnstableApi
@SuppressLint("ViewConstructor")
internal class LazyPage(private val host: MainActivity) : FrameLayout(host) {
    /** Told of the card that focus came to. */
    var onCardFocused: (Int) -> Unit = {}

    /** Whether Up from the first row stays there, because rows above it are on their way. */
    var isTopHeld: () -> Boolean = { false }

    /** Told how far the page is scrolled, as a View's scroll listener is. */
    private var onScrolled: IntConsumer? = null

    private val state = LazyPageState(::cardFocused)
    private val header = HeaderFrame()
    private var lastMoveMs = 0L

    /** The rows, for a fade when they change. */
    val rowsView = ComposeView(host)

    init {
        rowsView.setContent {
            QueuePilotTvTheme(scale = host.ui.scale) { LazyPageRows(state, ::headerPlaced) }
        }
        addView(rowsView, LayoutParams(-1, -1))
        addView(header, LayoutParams(-1, -2))
        // The header is drawn over the rows, so it is added after them, but it reads first.
        rowsView.id = generateViewId()
        header.accessibilityTraversalBefore = rowsView.id
    }

    /** Puts [views] at the top of the page. */
    fun setHeader(views: LinearLayout) = header.addView(views, LayoutParams(-1, -2))

    fun show(rows: List<PageRow>) = state.show(rows)

    fun showBelow(added: List<PageRow>) = state.show(state.rows + added)

    fun showAbove(added: List<PageRow>) = state.showAbove(added)

    /** Tells [listener] now, and whenever it changes, how far the page is scrolled, in pixels. */
    fun followScroll(listener: IntConsumer) {
        onScrolled = listener
        listener.accept(-header.translationY.roundToInt())
    }

    fun scrollToTop() = state.scrollToTop()

    /** The card that has focus, or would have it if focus came back to the cards. */
    val focusedCard: Int? get() = state.target

    val hasCards: Boolean get() = state.firstRow != null

    /** The view that has the window's focus while a card is focused. */
    private val rowsFocus: View? get() = rowsView.getChildAt(0)

    /**
     * That view while focus is on the first card, where the screen put it, or null once it is
     * elsewhere. A part of the header that loads late takes focus only from there.
     */
    fun restingFocus(): View? {
        val first = state.firstRow?.cards?.firstOrNull()?.id
        return rowsFocus.takeIf { state.target == null || state.target == first }
    }

    fun isInHeader(view: View): Boolean = isInside(header, view)

    /** Focuses card [id]; [isFromTouch] also after a tap, when Android shows no focus. */
    fun focusCard(id: Int, isFromTouch: Boolean) {
        state.aim(id)
        if (isInTouchMode) {
            if (!isFromTouch) return
            rowsFocus?.requestFocusFromTouch()
        }
        state.focus(id, isQuick = true)
    }

    private fun cardFocused(card: PageCard) {
        // MainActivity remembers a screen's place by its focused view's name.
        rowsFocus?.tag = ScreenHost.FocusKey(card.spoken)
        onCardFocused(card.id)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // The header first, so the list leaves room for its new height in the same frame.
        measureHeader(widthMeasureSpec)
        if (state.headerHeight != header.measuredHeight) {
            Snapshot.withMutableSnapshot { state.headerHeight = header.measuredHeight }
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun measureHeader(widthSpec: Int) = header.measure(
        MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthSpec), MeasureSpec.EXACTLY),
        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
    )

    override fun measureChildWithMargins(
        child: View,
        widthSpec: Int,
        widthUsed: Int,
        heightSpec: Int,
        heightUsed: Int
    ) {
        // It may be taller than the screen.
        if (child === header) {
            measureHeader(widthSpec)
        } else {
            super.measureChildWithMargins(child, widthSpec, widthUsed, heightSpec, heightUsed)
        }
    }

    private fun headerPlaced(top: Int?) {
        val place = top ?: -maxOf(header.height, height)
        if (header.translationY == place.toFloat()) return
        header.translationY = place.toFloat()
        onScrolled?.accept(-place)
    }

    /** Scrolls a header view that took focus into view, as Android's ScrollView does. */
    override fun requestChildFocus(child: View, focused: View) {
        super.requestChildFocus(child, focused)
        if (child !== header || !isLaidOut) return
        state.stopWaiting()
        state.bringHeaderNear()
        val rect = rectIn(header, focused)
        val top = state.headerTop() + rect.top
        val distance = PageNav.reveal(top, top + rect.bottom - rect.top, height)
        state.scrollBy(distance, takeQuick())
    }

    // The arrow keys.

    /** An arrow key anywhere on the screen, before a view sees it; true when it is used up. */
    fun onKey(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN || !isAttachedToWindow) return false
        val key = KEYS[event.keyCode] ?: return false
        val focused = rootView.findFocus() ?: return false
        return when {
            isInside(rowsView, focused) -> fromCard(key)
            isInHeader(focused) -> fromHeader(key, focused)
            else -> fromOutside(key, focused)
        }
    }

    private fun fromCard(key: PageKey): Boolean {
        val target = state.target
        val place = state.place(target)
        val isLost = !state.isFocused && target != null && state.rect(target) == null
        if (target == null || place == null || isLost) {
            // After a tap or a swipe, the remote starts from what is on the screen.
            val seen = state.visibleCards().firstOrNull { it.second.top >= 0 } ?: return false
            return moveTo(seen.first.id, key)
        }
        return when (val move = PageNav.move(place, key, state.sizes)) {
            is PageMove.To -> state.cardAt(move.place)?.let { moveTo(it.id, key) } ?: true

            PageMove.End -> {
                state.scrollBy(state.longestStep, takeQuick())
                true
            }

            PageMove.Leave -> {
                if (key == PageKey.UP) toHeader(target) else toSide(key, target)
                true
            }
        }
    }

    private fun moveTo(id: Int, key: PageKey): Boolean {
        playSoundEffect(SoundEffectConstants.getContantForFocusDirection(DIRECTIONS.getValue(key)))
        state.focus(id, takeQuick())
        return true
    }

    private fun toHeader(from: Int) {
        if (isTopHeld()) return
        state.bringHeaderNear()
        val source = state.rect(from) ?: return
        val views = headerViews(PageKey.UP)
        val next = PageNav.nearest(source, PageKey.UP, views.map { it.second })
        if (next >= 0) {
            give(views[next].first, PageKey.UP, source)
        } else {
            state.scrollBy(-state.longestStep, takeQuick())
        }
    }

    /** Left to the rail, or Right to the letter bar, by Android's own search. */
    private fun toSide(key: PageKey, from: Int) {
        val rect = state.rect(from)?.toAndroid() ?: return
        val root = host.shellRoot
        root.offsetDescendantRectToMyCoords(this, rect)
        val next =
            FocusFinder.getInstance().findNextFocusFromRect(root, rect, DIRECTIONS.getValue(key))
        if (next == null || isInside(this, next)) return
        root.offsetRectIntoDescendantCoords(next, rect)
        if (next.requestFocus(DIRECTIONS.getValue(key), rect)) state.stopWaiting()
    }

    private fun fromHeader(key: PageKey, focused: View): Boolean {
        if (key == PageKey.LEFT || key == PageKey.RIGHT) return false
        val source = headerRect(focused)
        val views = headerViews(key).filter { it.first !== focused }
        val cards = if (key == PageKey.DOWN) firstCards() else emptyList()
        val next =
            PageNav.nearest(source, key, views.map { it.second } + cards.map { it.second })
        when {
            next in views.indices -> give(views[next].first, key, source)

            next >= 0 -> moveTo(cards[next - views.size].first, key)

            else -> {
                val step = state.longestStep
                state.scrollBy(if (key == PageKey.UP) -step else step, takeQuick())
            }
        }
        return true
    }

    /** Right from the rail or Left from the letter bar, to what is straight across. */
    private fun fromOutside(key: PageKey, focused: View): Boolean {
        if (key == PageKey.UP || key == PageKey.DOWN) return false
        val rect = Rect()
        focused.getDrawingRect(rect)
        host.shellRoot.offsetDescendantRectToMyCoords(focused, rect)
        host.shellRoot.offsetRectIntoDescendantCoords(this, rect)
        val source = rect.toPage()
        val views = headerViews(key)
        val cards = state.visibleCards().map { it.first.id to it.second }
        val next =
            PageNav.nearest(source, key, views.map { it.second } + cards.map { it.second })
        if (next < 0) return false
        if (next in views.indices) {
            give(views[next].first, key, source)
        } else {
            moveTo(cards[next - views.size].first, key)
        }
        return true
    }

    /** The first row's cards; below the header when they are not laid out. */
    private fun firstCards(): List<Pair<Int, PageRect>> {
        val cards = state.firstRow?.cards.orEmpty()
        val drawn = cards.mapNotNull { card -> state.rect(card.id)?.let { card.id to it } }
        if (drawn.isNotEmpty() || cards.isEmpty()) return drawn
        val top = state.headerTop() + header.height
        return listOf(cards.first().id to PageRect(0, top, width, top + height))
    }

    private fun headerViews(key: PageKey): List<Pair<View, PageRect>> =
        header.getFocusables(DIRECTIONS.getValue(key)).map { it to headerRect(it) }

    private fun headerRect(view: View): PageRect {
        val top = state.headerTop()
        return rectIn(header, view).apply { offset(0, top) }.toPage()
    }

    private fun give(view: View, key: PageKey, source: PageRect) {
        val rect = source.toAndroid().apply { offset(0, -state.headerTop()) }
        header.offsetRectIntoDescendantCoords(view, rect)
        val direction = DIRECTIONS.getValue(key)
        if (view.requestFocus(direction, rect)) {
            playSoundEffect(SoundEffectConstants.getContantForFocusDirection(direction))
        }
    }

    /** Whether this move follows the last one at once, as while a key is held. */
    private fun takeQuick(): Boolean {
        val now = android.os.SystemClock.uptimeMillis()
        return (now - lastMoveMs < QUICK_MS).also { lastMoveMs = now }
    }

    private fun isInside(parent: View, view: View): Boolean =
        generateSequence(view) { it.parent as? View }.any { it === parent }

    // A drag that starts on the header scrolls the page too.

    private val slop = ViewConfiguration.get(host).scaledTouchSlop
    private var down: MotionEvent? = null

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        val start = down
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                header.isTouched = false
                start?.recycle()
                down = MotionEvent.obtain(event)
            }

            MotionEvent.ACTION_MOVE ->
                if (start != null && header.isTouched) {
                    val across = abs(event.x - start.x)
                    val along = abs(event.y - start.y)
                    if (along > slop && along > across) {
                        rowsView.dispatchTouchEvent(start)
                        return true
                    }
                }
        }
        return false
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean =
        header.isTouched && rowsView.dispatchTouchEvent(event)

    private inner class HeaderFrame : FrameLayout(host) {
        /** Whether a view in the header took the touch in progress. */
        var isTouched = false

        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            val isTaken = super.dispatchTouchEvent(event)
            if (event.actionMasked == MotionEvent.ACTION_DOWN) isTouched = isTaken
            return isTaken
        }
    }

    companion object {
        /** The shell with a lazy page in place of its scrolling column, which is its header. */
        @JvmStatic
        fun open(host: MainActivity, selected: String): LazyPage {
            val page = LazyPage(host)
            host.shell(selected, page)
            val content = host.content
            (content.parent as? android.view.ViewGroup)?.removeView(content)
            content.setPadding(content.paddingLeft, content.paddingTop, content.paddingRight, 0)
            page.setHeader(content)
            host.lazyPage = page
            return page
        }

        /** Two moves closer than this scroll in one step (ScrollView.ANIMATED_SCROLL_GAP). */
        private const val QUICK_MS = 250L

        private val KEYS =
            mapOf(
                KeyEvent.KEYCODE_DPAD_UP to PageKey.UP,
                KeyEvent.KEYCODE_DPAD_DOWN to PageKey.DOWN,
                KeyEvent.KEYCODE_DPAD_LEFT to PageKey.LEFT,
                KeyEvent.KEYCODE_DPAD_RIGHT to PageKey.RIGHT
            )
        private val DIRECTIONS =
            mapOf(
                PageKey.UP to View.FOCUS_UP,
                PageKey.DOWN to View.FOCUS_DOWN,
                PageKey.LEFT to View.FOCUS_LEFT,
                PageKey.RIGHT to View.FOCUS_RIGHT
            )

        /** A view's rectangle in one of its parents, which a transform does not change. */
        private fun rectIn(parent: android.view.ViewGroup, view: View): Rect = Rect().also {
            view.getDrawingRect(it)
            parent.offsetDescendantRectToMyCoords(view, it)
        }

        private fun Rect.toPage() = PageRect(left, top, right, bottom)

        private fun PageRect.toAndroid() = Rect(left, top, right, bottom)
    }
}
