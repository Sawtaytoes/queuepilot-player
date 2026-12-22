package dev.queuepilot.player

import android.annotation.SuppressLint
import android.view.KeyEvent
import android.view.MotionEvent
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
 * The page moves focus itself ([LazyPageKeys]).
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

    /** The rows, for a fade when they change. */
    val rowsView = ComposeView(host)
    private val keys = LazyPageKeys(host, this, state, header)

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

    fun showAbove(added: List<PageRow>) = state.showAbove(added, header.hasFocus())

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

    fun isInHeader(view: View): Boolean = view.isInside(header)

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
        val rect = rectIn(header, focused)
        state.revealHeader(rect.top, rect.bottom, keys.takeQuick())
    }

    /** An arrow key anywhere on the screen, before a view sees it; true when it is used up. */
    fun onKey(event: KeyEvent): Boolean = isAttachedToWindow && keys.onKey(event)

    // A drag that starts on the header scrolls the page too.

    private val slop = ViewConfiguration.get(host).scaledTouchSlop
    private var down: MotionEvent? = null

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        val start = down
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                header.isTouched = false
                forgetTouch()
                down = MotionEvent.obtain(event)
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> forgetTouch()

            MotionEvent.ACTION_MOVE ->
                if (start != null && header.isTouched) {
                    val across = abs(event.x - start.x)
                    val along = abs(event.y - start.y)
                    if (along > slop && along > across) {
                        rowsView.dispatchTouchEvent(start)
                        forgetTouch()
                        return true
                    }
                }
        }
        return false
    }

    private fun forgetTouch() {
        down?.recycle()
        down = null
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        forgetTouch()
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
    }
}
