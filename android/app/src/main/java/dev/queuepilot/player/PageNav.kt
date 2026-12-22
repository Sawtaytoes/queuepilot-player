package dev.queuepilot.player

import kotlin.math.abs

/** An arrow key on a page of cards. */
internal enum class PageKey { UP, DOWN, LEFT, RIGHT }

/** A card's place on a page: its row among the page's rows, and its column in that row. */
internal data class PagePlace(val row: Int, val column: Int)

/** Where an arrow key takes focus from a card. */
internal sealed interface PageMove {
    data class To(val place: PagePlace) : PageMove

    /** Off the cards: up to the page's header, or sideways to the rail or the letter bar. */
    data object Leave : PageMove

    /** There is no card further down. */
    data object End : PageMove
}

/** A rectangle in pixels. Android's own Rect does nothing in the JVM unit tests. */
internal data class PageRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2
}

/**
 * The arrow keys of a page of cards ([LazyPage]). A lazy page has only the cards near the screen,
 * so a search among the drawn cards could pick a wrong one while a key is held. Within the cards,
 * a move is counted in rows and columns instead. Only a move between the cards and the views
 * around them compares rectangles.
 */
internal object PageNav {
    /**
     * The move from [from] on [key]. [sizes] holds the number of cards in each row; a row
     * without cards, such as a heading, is stepped over. A shorter row takes its last card.
     */
    fun move(from: PagePlace, key: PageKey, sizes: List<Int>): PageMove = when (key) {
        PageKey.LEFT ->
            if (from.column > 0) {
                PageMove.To(from.copy(column = from.column - 1))
            } else {
                PageMove.Leave
            }

        PageKey.RIGHT ->
            if (from.column + 1 < (sizes.getOrNull(from.row) ?: 0)) {
                PageMove.To(from.copy(column = from.column + 1))
            } else {
                PageMove.Leave
            }

        PageKey.UP ->
            (from.row - 1 downTo 0).firstOrNull { it < sizes.size && sizes[it] > 0 }
                ?.let { PageMove.To(inRow(it, from.column, sizes)) } ?: PageMove.Leave

        PageKey.DOWN ->
            (from.row + 1..sizes.lastIndex).firstOrNull { sizes[it] > 0 }
                ?.let { PageMove.To(inRow(it, from.column, sizes)) } ?: PageMove.End
    }

    private fun inRow(row: Int, column: Int, sizes: List<Int>): PagePlace =
        PagePlace(row, minOf(column, sizes[row] - 1))

    /**
     * How far to scroll down so [top] to [bottom] is on a screen [height] pixels tall: the
     * shortest way, and nothing when it is already there, as Android's ScrollView does.
     * Something taller than the screen shows the edge that focus came to first.
     */
    fun reveal(top: Int, bottom: Int, height: Int): Int = when {
        bottom > height && top > 0 -> if (bottom - top > height) top else bottom - height
        top < 0 && bottom < height -> if (bottom - top > height) bottom - height else top
        else -> 0
    }

    /**
     * The index of the rectangle that focus goes to from [source] on [key], or -1 when none is in
     * that direction. These are the rules of Android's FocusFinder, which moves focus on the
     * app's View screens, so a move onto or off the cards lands where it does there.
     */
    fun nearest(source: PageRect, key: PageKey, candidates: List<PageRect>): Int {
        var best = -1
        for ((index, rect) in candidates.withIndex()) {
            if (!isCandidate(source, rect, key)) continue
            if (best < 0 || isBetter(source, rect, candidates[best], key)) best = index
        }
        return best
    }

    /** Whether a page [width] by [height] pixels large shows a part of [rect]. */
    fun isOnScreen(rect: PageRect, width: Int, height: Int): Boolean =
        rect.right > 0 && rect.left < width && rect.bottom > 0 && rect.top < height

    /**
     * Where the first row on the screen, item [index], is after [added] rows come above it: the
     * page scrolls there to stand still. Null to stay at the top, where the header has focus.
     */
    fun anchorAfter(index: Int?, added: Int, isHeaderFocused: Boolean): Int? =
        if (index == null || isHeaderFocused) null else index + added

    private fun isCandidate(from: PageRect, to: PageRect, key: PageKey): Boolean = when (key) {
        PageKey.LEFT ->
            (from.right > to.right || from.left >= to.right) && from.left > to.left

        PageKey.RIGHT ->
            (from.left < to.left || from.right <= to.left) && from.right < to.right

        PageKey.UP ->
            (from.bottom > to.bottom || from.top >= to.bottom) && from.top > to.top

        PageKey.DOWN ->
            (from.top < to.top || from.bottom <= to.top) && from.bottom < to.bottom
    }

    private fun isBetter(from: PageRect, one: PageRect, two: PageRect, key: PageKey): Boolean {
        if (beamBeats(from, one, two, key)) return true
        if (beamBeats(from, two, one, key)) return false
        return distance(from, one, key) < distance(from, two, key)
    }

    /** [one] is straight ahead of [from], and [two] is not and is no closer. */
    private fun beamBeats(from: PageRect, one: PageRect, two: PageRect, key: PageKey): Boolean {
        if (isInBeam(from, two, key) || !isInBeam(from, one, key)) return false
        if (gap(from, two, key) < 0) return true
        if (key == PageKey.LEFT || key == PageKey.RIGHT) return true
        return maxOf(0, gap(from, one, key)) < maxOf(1, farGap(from, two, key))
    }

    private fun isInBeam(from: PageRect, to: PageRect, key: PageKey): Boolean = when (key) {
        PageKey.LEFT, PageKey.RIGHT -> to.bottom > from.top && to.top < from.bottom
        PageKey.UP, PageKey.DOWN -> to.right > from.left && to.left < from.right
    }

    /** From the edge of [from] to the near edge of [to]; negative when they overlap that way. */
    private fun gap(from: PageRect, to: PageRect, key: PageKey): Int = when (key) {
        PageKey.LEFT -> from.left - to.right
        PageKey.RIGHT -> to.left - from.right
        PageKey.UP -> from.top - to.bottom
        PageKey.DOWN -> to.top - from.bottom
    }

    private fun farGap(from: PageRect, to: PageRect, key: PageKey): Int = when (key) {
        PageKey.LEFT -> from.left - to.left
        PageKey.RIGHT -> to.right - from.right
        PageKey.UP -> from.top - to.top
        PageKey.DOWN -> to.bottom - from.bottom
    }

    private fun distance(from: PageRect, to: PageRect, key: PageKey): Long {
        val ahead = maxOf(0, gap(from, to, key)).toLong()
        val aside =
            if (key == PageKey.LEFT || key == PageKey.RIGHT) {
                abs(from.centerY - to.centerY)
            } else {
                abs(from.centerX - to.centerX)
            }.toLong()
        return 13 * ahead * ahead + aside * aside
    }
}
