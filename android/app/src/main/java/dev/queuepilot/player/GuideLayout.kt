package dev.queuepilot.player

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** One block of a guide row: an item, when it plays, and where it is drawn, in dp from Now. */
internal data class GuideBlock(
    val index: Int,
    val item: GuideItem,
    val startMs: Long,
    val endMs: Long,
    val x0: Float,
    val x1: Float
)

/** A row's blocks, where the last one ends on screen ([endX]) and on the clock ([endMs]). */
internal data class GuidePlan(val blocks: List<GuideBlock>, val endX: Float, val endMs: Long)

/** The words drawn on a block, and how far right of its edge they start ([inset], in dp). */
internal data class BlockLabel(
    val title: String,
    val titleLines: Int,
    val detail: String,
    val inset: Float
)

/**
 * Where the guide draws each block, on one fixed time scale shared by every row: 2 h 47 min
 * across the timeline of a 1920-pixel screen at 1.5 pixels a dp, so 8 pixels (16/3 dp) a minute.
 * A block is never narrower than [MIN_BLOCK]: a short title is drawn wider than its length and
 * pushes the rest of its row right, and its start time is still printed on it.
 */
internal object GuideLayout {
    /**
     * How much a focused block [width] dp wide grows. A long block grows by the same few dp as a
     * short one, so it covers no more of the block after it and its ring stays on the screen.
     */
    fun lift(width: Float): Float = 1f + minOf(LIFT, LIFT_WIDTH / width.coerceAtLeast(1f))

    private const val LIFT = 0.04f
    private const val LIFT_WIDTH = 8f

    const val DP_PER_MINUTE = 16f / 3f
    const val MIN_BLOCK = 128f

    /**
     * The room kept after the last block for the stop marker at the normal system font size. Its
     * words fit in what is left after its edge line and icon: about 30 letters of each line. A
     * larger system font widens it by the same factor ([stopWidth]), so its words still fit.
     */
    const val STOP_WIDTH = 240f

    /** The stop marker's width at the system font scale [fontScale]; never narrower than normal. */
    fun stopWidth(fontScale: Float): Float = STOP_WIDTH * max(1f, fontScale)

    /**
     * The lines a block's title may take: two when two title lines of height [twoTitleLines] and
     * a detail line of [detailLine] fit in [room], else one. All three are in the same unit.
     */
    fun titleLines(twoTitleLines: Float, detailLine: Float, room: Float): Int =
        if (twoTitleLines + detailLine <= room) 2 else 1

    /** The space between blocks, inside each block's own width. */
    const val GAP = 4f

    /** The text's padding inside a block: 8 dp before it and 6 after. */
    const val TEXT_PAD = 14f

    /** Less room than this is a sliver at the edge, which carries no words. */
    const val SLIVER = 40f

    /** A block brought into view keeps this much of the one before it showing. */
    const val EDGE = 40f

    /** Up and Down aim this far right of the focused block's visible left edge. */
    const val ANCHOR = 20f

    fun widthOf(ms: Long): Float = ms / 60_000f * DP_PER_MINUTE

    /** The room every ruler label keeps from the timeline's edges, so none touches one. */
    const val RULER_EDGE = 4f

    /**
     * Whether a ruler label from [left], [width] wide (dp from Now), is whole in the view when
     * the timeline is at [offset] and [viewport] wide. A label that an edge would cut is not
     * drawn: the ruler shows whole times or none.
     */
    fun isWhole(left: Float, width: Float, offset: Float, viewport: Float): Boolean =
        left >= offset + RULER_EDGE && left + width <= offset + viewport - RULER_EDGE

    /** Lays out a row's items from [nowMs], one after another. */
    fun plan(items: List<GuideItem>, nowMs: Long): GuidePlan {
        var time = nowMs
        var x = 0f
        val blocks =
            items.mapIndexed { index, item ->
                val length = item.remainingMs
                val width = max(MIN_BLOCK, widthOf(length))
                val block = GuideBlock(index, item, time, time + length, x, x + width)
                time += length
                x += width
                block
            }
        return GuidePlan(blocks, x, time)
    }

    /**
     * The timeline's scroll offset that shows block [index] whole: the first block puts the guide
     * back at Now; a block cut at the left edge comes in with [EDGE] of room before it; one cut at
     * the right edge comes in far enough to show it, and with the stop marker after a last block
     * when the two fit together. A block already in view leaves the offset alone. [stop] is the
     * marker's width ([stopWidth]).
     */
    fun offsetFor(
        plan: GuidePlan,
        index: Int,
        offset: Float,
        viewport: Float,
        stop: Float = STOP_WIDTH
    ): Float {
        val block = plan.blocks.getOrNull(index) ?: return offset
        if (index == 0) return 0f
        val isLast = index == plan.blocks.lastIndex
        val width = block.x1 - block.x0
        val isMarkerShown = isLast && width + stop < viewport - EDGE
        val right = if (isMarkerShown) block.x1 + stop else block.x1
        var wanted = offset
        if (block.x0 < offset) {
            wanted = block.x0 - EDGE
        } else if (right > offset + viewport) {
            wanted = min(block.x0 - EDGE, right - viewport + GAP * 4)
        }
        return max(0f, wanted)
    }

    /**
     * Where the stop marker is drawn when the timeline is at [offset], in dp from Now; null when it
     * is not drawn. It follows the last block when it fits whole, and stays off screen while the
     * right edge would cut it. Once the row ends left of the view, it stays at the left edge, so
     * a row that has ended still says how it ends. No edge ever cuts it.
     */
    fun markerX(plan: GuidePlan, offset: Float, viewport: Float, stop: Float = STOP_WIDTH): Float? {
        if (plan.blocks.isEmpty()) return null
        val x = max(plan.endX, offset)
        return if (x + stop <= offset + viewport) x else null
    }

    /**
     * The offset that shows the stop marker whole, for Right on a row's last block when its
     * marker is hidden: the marker comes in at the right edge, even if the block's start leaves
     * the view. Null when the marker is already whole or is wider than the view.
     */
    fun offsetForMarker(
        plan: GuidePlan,
        offset: Float,
        viewport: Float,
        stop: Float = STOP_WIDTH
    ): Float? {
        if (plan.blocks.isEmpty() || stop + GAP * 4 > viewport) return null
        if (markerX(plan, offset, viewport, stop) != null) return null
        return max(0f, plan.endX + stop - viewport + GAP * 4)
    }

    /** Where Up and Down aim from a block: just inside its visible left edge. */
    fun anchor(block: GuideBlock, offset: Float): Float = max(block.x0, offset) + ANCHOR

    /** The block under [anchor] in another row, or the nearest one; -1 for an empty row. */
    fun under(plan: GuidePlan, anchor: Float): Int {
        val hit = plan.blocks.firstOrNull { it.x0 - GAP <= anchor && anchor <= it.x1 }
        if (hit != null) return hit.index
        val nearest = plan.blocks.minByOrNull { min(abs(it.x0 - anchor), abs(it.x1 - anchor)) }
        return nearest?.index ?: -1
    }

    /** The first block the timeline shows at [offset], for Right from a queue's name. */
    fun firstVisible(plan: GuidePlan, offset: Float): Int =
        plan.blocks.firstOrNull { it.x1 - offset > SLIVER }?.index ?: plan.blocks.lastIndex

    /**
     * The words on block [index] when the timeline is at [offset] and [viewport] dp wide. Every
     * block names its own title. The first visible block of a run of one show names the show on
     * up to two lines; a later block of the same show names it when it fits on one line, and a
     * narrow one reads "E21" over "8:33 PM". A block at the left edge counts as the first of its
     * run unless the block before it still shows its words; a sliver carries no words (null).
     * [fits] says whether text fits on one line in the room given, as a title or as the smaller
     * detail line.
     */
    fun label(
        plan: GuidePlan,
        index: Int,
        offset: Float,
        viewport: Float,
        clock: (Long) -> String,
        fits: (text: String, isTitle: Boolean, room: Float) -> Boolean
    ): BlockLabel? {
        val block = plan.blocks.getOrNull(index) ?: return null
        val room = room(block, offset, viewport)
        if (room < SLIVER) return null
        val inset = max(block.x0, offset) - block.x0
        val item = block.item
        val previous = plan.blocks.getOrNull(index - 1)
        val isSameShow =
            previous != null &&
                previous.item.isSameShow(item) &&
                room(previous, offset, viewport) >= SLIVER
        val time = clock(block.startMs)
        val code = GuideText.code(item, plan.blocks.map { it.item })
        val details =
            if (item.isEpisode) {
                listOf(
                    listOf(code, item.title, time),
                    listOf(code, time),
                    listOf(code),
                    listOf(time)
                )
                    .map { parts -> parts.filter { it.isNotBlank() }.joinToString(" · ") }
                    .filter { it.isNotEmpty() }
                    .distinct()
            } else {
                listOf(time)
            }
        val detail = details.firstOrNull { fits(it, false, room) }
        return when {
            !isSameShow -> BlockLabel(item.name, 2, detail ?: time, inset)
            fits(item.name, true, room) -> BlockLabel(item.name, 1, detail ?: code, inset)
            else -> BlockLabel(code.ifEmpty { time }, 1, if (code.isEmpty()) "" else time, inset)
        }
    }

    /** The width a block's words have where it is visible, after its gap and padding. */
    fun room(block: GuideBlock, offset: Float, viewport: Float): Float {
        val left = max(block.x0, offset)
        val right = min(block.x1, offset + viewport)
        return right - left - GAP - TEXT_PAD
    }
}
