package dev.queuepilot.player

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import org.json.JSONObject

/** A queue as Home lists it, from `GET /api/native/queues`, in QueuePilot's order. */
internal data class GuideQueue(
    val id: String,
    val title: String,
    val audience: String,
    val people: List<String>,
    val kind: String,
    val playsAs: String,
    val json: JSONObject,
    /** [audience] with first names, where they tell people apart; read out in full. */
    val shortAudience: String = audience,
    /** The queue's place among every queue, which gives it its color. */
    val color: Int = 0
)

/** What a queue's row shows. */
internal sealed interface GuideCell {
    /** Not answered yet: a quiet loading note. */
    data object Loading : GuideCell

    data class Loaded(val row: GuideRow, val fetchedAtMs: Long) : GuideCell

    /** QueuePilot gave no row; [message] says why, in plain words. */
    data class Failed(val message: String, val fetchedAtMs: Long) : GuideCell

    /** The queue list is the TV's saved copy, so no row is asked for until QueuePilot answers. */
    data object Saved : GuideCell
}

/** Where focus is on Home, by queue id, so a place survives a new queue list. */
internal sealed interface GuideFocus {
    /** The "Watching · Change" control at the top left of the guide. */
    data object Watch : GuideFocus

    /** A queue's name, faces, and audience in the left column. */
    data class Head(val id: String) : GuideFocus

    /** Block [index] of a row; a row without blocks has one message cell, index 0. */
    data class Block(val id: String, val index: Int) : GuideFocus

    /** A card in the Continue watching row under the guide. */
    data class Tile(val index: Int) : GuideFocus
}

internal enum class GuideKey { UP, DOWN, LEFT, RIGHT }

/** A D-pad press's result on Home. */
internal sealed interface GuideMove {
    data class To(val target: GuideFocus) : GuideMove

    /** Nothing in that direction: the press is used up and focus stays. */
    data object Stay : GuideMove

    /** Android moves focus, which leaves the guide for the navigation rail. */
    data object Pass : GuideMove
}

/** A row as navigation sees it: its blocks, or null for a row shown as one message cell. */
internal data class GuideNavRow(val id: String, val plan: GuidePlan?) {
    val lastIndex: Int get() = (plan?.blocks?.size ?: 1).coerceAtLeast(1) - 1
}

/**
 * The D-pad on Home. Up and Down move between rows: from a block to the block under it by its
 * place on the timeline, and from a name to the next name. Up from the first row reaches the
 * Watching control, and Down from the last row reaches Continue watching; Up from there returns
 * to the last row's first block. Left from a row's first block reaches its name, and Left from a
 * name, the Watching control, or the first card leaves for the rail.
 */
internal object GuideNav {
    fun move(
        from: GuideFocus,
        key: GuideKey,
        rows: List<GuideNavRow>,
        offset: Float,
        tiles: Int
    ): GuideMove {
        val firstRow = rows.firstOrNull()
        return when (from) {
            GuideFocus.Watch -> when (key) {
                GuideKey.DOWN -> when {
                    firstRow != null -> GuideMove.To(GuideFocus.Head(firstRow.id))
                    tiles > 0 -> GuideMove.To(GuideFocus.Tile(0))
                    else -> GuideMove.Stay
                }

                GuideKey.LEFT -> GuideMove.Pass

                else -> GuideMove.Stay
            }

            is GuideFocus.Head -> {
                val at = rows.indexOfFirst { it.id == from.id }
                if (at < 0) return GuideMove.To(GuideFocus.Watch)
                when (key) {
                    GuideKey.UP -> GuideMove.To(
                        if (at == 0) GuideFocus.Watch else GuideFocus.Head(rows[at - 1].id)
                    )

                    GuideKey.DOWN -> when {
                        at < rows.lastIndex -> GuideMove.To(GuideFocus.Head(rows[at + 1].id))
                        tiles > 0 -> GuideMove.To(GuideFocus.Tile(0))
                        else -> GuideMove.Stay
                    }

                    GuideKey.RIGHT -> {
                        val plan = rows[at].plan
                        val index = if (plan == null) 0 else GuideLayout.firstVisible(plan, offset)
                        GuideMove.To(GuideFocus.Block(from.id, index.coerceAtLeast(0)))
                    }

                    GuideKey.LEFT -> GuideMove.Pass
                }
            }

            is GuideFocus.Block -> block(from, key, rows, offset, tiles)

            is GuideFocus.Tile -> when (key) {
                GuideKey.LEFT ->
                    if (from.index ==
                        0
                    ) {
                        GuideMove.Pass
                    } else {
                        GuideMove.To(GuideFocus.Tile(from.index - 1))
                    }

                GuideKey.RIGHT ->
                    if (from.index <
                        tiles - 1
                    ) {
                        GuideMove.To(GuideFocus.Tile(from.index + 1))
                    } else {
                        GuideMove.Stay
                    }

                GuideKey.UP -> GuideMove.To(
                    rows.lastOrNull()?.let {
                        GuideFocus.Block(it.id, 0)
                    } ?: GuideFocus.Watch
                )

                GuideKey.DOWN -> GuideMove.Stay
            }
        }
    }

    private fun block(
        from: GuideFocus.Block,
        key: GuideKey,
        rows: List<GuideNavRow>,
        offset: Float,
        tiles: Int
    ): GuideMove {
        val at = rows.indexOfFirst { it.id == from.id }
        if (at < 0) return GuideMove.To(GuideFocus.Watch)
        val row = rows[at]
        val index = from.index.coerceIn(0, row.lastIndex)
        return when (key) {
            GuideKey.LEFT -> GuideMove.To(
                if (index == 0) GuideFocus.Head(row.id) else GuideFocus.Block(row.id, index - 1)
            )

            GuideKey.RIGHT ->
                if (index <
                    row.lastIndex
                ) {
                    GuideMove.To(GuideFocus.Block(row.id, index + 1))
                } else {
                    GuideMove.Stay
                }

            GuideKey.UP, GuideKey.DOWN -> {
                val next = at + if (key == GuideKey.UP) -1 else 1
                when {
                    next < 0 -> GuideMove.To(GuideFocus.Watch)

                    next > rows.lastIndex -> if (tiles >
                        0
                    ) {
                        GuideMove.To(GuideFocus.Tile(0))
                    } else {
                        GuideMove.Stay
                    }

                    else -> {
                        val block = row.plan?.blocks?.getOrNull(index)
                        val anchor = if (block ==
                            null
                        ) {
                            offset + GuideLayout.ANCHOR
                        } else {
                            GuideLayout.anchor(block, offset)
                        }
                        GuideMove.To(GuideFocus.Block(rows[next].id, under(rows[next], anchor)))
                    }
                }
            }
        }
    }

    /** The block of [row] under [anchor]; a row of one message cell has only index 0. */
    fun under(row: GuideNavRow, anchor: Float): Int {
        val plan = row.plan ?: return 0
        return GuideLayout.under(plan, anchor).coerceAtLeast(0)
    }
}

/** Who is watching, for the Watching control: Everyone, or the people picked. */
internal data class GuideWatching(val people: List<WatchingPerson>) {
    val isEveryone: Boolean get() = people.isEmpty()
    val label: String get() = WatchingText.names(people.map { it.name })
}

/**
 * What Home shows. It outlives each drawing of Home, so coming back shows the last rows, the
 * scroll position, and the focused place at once, while the rows are read again.
 */
@Stable
internal class GuideState {
    var queues by mutableStateOf(emptyList<GuideQueue>())
    val cells = mutableStateMapOf<String, GuideCell>()

    /** Every queue QueuePilot lists, before the people filter. */
    var totalQueues by mutableIntStateOf(0)

    /** A line above the rows: the saved copy, an outage, or no queue for these people. */
    var notice by mutableStateOf<String?>("Finding your queues…")
    var watching by mutableStateOf(GuideWatching(emptyList()))

    /** Each person's bedtime, for the ruler's flags, a row's notches, and the top area's line. */
    var bedtimes by mutableStateOf(GuideBedtimes())

    /** Each QueuePilot person's name by id, for the letter on a face without a photo. */
    var names by mutableStateOf(emptyMap<String, String>())
    val faces = mutableStateMapOf<String, ImageBitmap>()
    var focus by mutableStateOf<GuideFocus>(GuideFocus.Watch)

    /** Counts requests to move the real focus to [focus]; the screen acts on each new count. */
    var focusAsked by mutableIntStateOf(0)

    /**
     * False from each drawing of Home until the screen has placed focus: Android focuses the
     * first view of a new screen on its own, which must not replace the remembered place.
     */
    var isFocusPlaced by mutableStateOf(false)

    /** Whether a place on the guide has the real focus, not the rail. Only then is a ring drawn. */
    var hasFocus by mutableStateOf(false)

    /**
     * False until the viewer moves or Home is drawn again with rows: until then, the first row
     * takes focus when it arrives.
     */
    var isPlaceKept = false

    /** The timeline's scroll offset, in dp from Now; every row and the ruler share it. */
    var offset by mutableFloatStateOf(0f)

    /** The timeline's visible width, in dp. */
    var viewport by mutableFloatStateOf(900f)

    /** The stop marker's width, in dp, for the system font size ([GuideLayout.stopWidth]). */
    var stopWidth by mutableFloatStateOf(GuideLayout.STOP_WIDTH)
    var nowMs by mutableLongStateOf(System.currentTimeMillis())

    /** The media server's own Continue watching row, or null until it answers. */
    var continues by mutableStateOf<List<PlexCatalog.Entry>?>(null)
    var continueNote by mutableStateOf("")

    /** The media server's name, for the Continue watching heading. */
    var source by mutableStateOf("")
    val list = LazyListState()

    /** The queues on screen, so their rows are asked for first. */
    var visible: Set<String> = emptySet()

    fun cell(id: String): GuideCell = cells[id] ?: GuideCell.Loading

    private val plans = HashMap<String, Triple<GuideRow, Long, GuidePlan>>()

    /** A row's blocks, or null while it shows one message cell. Kept until the row or Now moves. */
    fun plan(id: String): GuidePlan? {
        val row = (cells[id] as? GuideCell.Loaded)?.row ?: return null
        if (row.isEmpty) return null
        val now = nowMs
        val kept = plans[id]
        if (kept != null && kept.first === row && kept.second == now) return kept.third
        return GuideLayout.plan(row.items, now).also { plans[id] = Triple(row, now, it) }
    }

    fun navRows(): List<GuideNavRow> = queues.map { GuideNavRow(it.id, plan(it.id)) }

    /** The Continue watching cards Home draws. */
    val tiles: Int get() = (continues?.size ?: 0).coerceAtMost(MAX_TILES)

    /**
     * Moves Home's focus to [target], and the timeline so a block is in view. The screen moves
     * the real focus when [focusAsked] changes.
     */
    fun go(target: GuideFocus) {
        if (target is GuideFocus.Block) {
            plan(target.id)?.let {
                offset = GuideLayout.offsetFor(it, target.index, offset, viewport, stopWidth)
            }
        }
        focus = target
        focusAsked++
    }

    /**
     * Right on a row's last block: scrolls the row's stop marker into view when the block left
     * no room for it. False when there is nothing to show.
     */
    fun showEnd(): Boolean {
        val at = focus as? GuideFocus.Block ?: return false
        val plan = plan(at.id) ?: return false
        if (at.index != plan.blocks.lastIndex) return false
        offset = GuideLayout.offsetForMarker(plan, offset, viewport, stopWidth) ?: return false
        return true
    }

    /** The place to start from when the remembered one is gone: the first row, or Watching. */
    fun firstPlace(): GuideFocus =
        queues.firstOrNull()?.let { GuideFocus.Block(it.id, 0) } ?: GuideFocus.Watch

    /** Whether [place] is still on Home: a block only while its row still has it. */
    fun has(place: GuideFocus): Boolean = when (place) {
        GuideFocus.Watch -> true

        is GuideFocus.Head -> queue(place.id) != null

        is GuideFocus.Block ->
            queue(place.id) != null &&
                (place.index == 0 || place.index < (plan(place.id)?.blocks?.size ?: 1))

        is GuideFocus.Tile -> place.index < tiles
    }

    /** A new queue list failed: the rows shown stay, and a row never read says to reconnect. */
    fun unreachable() {
        notice = "QueuePilot couldn't be reached · rows may be out of date"
        for (queue in queues) {
            if (cell(queue.id) == GuideCell.Loading) cells[queue.id] = GuideCell.Saved
        }
    }

    /** [place], or the place nearest it when it is gone: the row's last block, or a card. */
    fun nearest(place: GuideFocus): GuideFocus = when {
        has(place) -> place

        place is GuideFocus.Block && queue(place.id) != null ->
            GuideFocus.Block(place.id, (plan(place.id)?.blocks?.size ?: 1) - 1)

        place is GuideFocus.Tile && tiles > 0 -> GuideFocus.Tile(tiles - 1)

        place is GuideFocus.Tile -> queues.lastOrNull()?.let { GuideFocus.Block(it.id, 0) }
            ?: GuideFocus.Watch

        else -> firstPlace()
    }

    /** Where [place] is in the list of rows: a queue's row, or the Continue row after them. */
    fun rowIndex(place: GuideFocus): Int? = when (place) {
        GuideFocus.Watch -> null
        is GuideFocus.Head -> queues.indexOfFirst { it.id == place.id }.takeIf { it >= 0 }
        is GuideFocus.Block -> queues.indexOfFirst { it.id == place.id }.takeIf { it >= 0 }
        is GuideFocus.Tile -> queues.size
    }

    companion object {
        const val MAX_TILES = 20
    }

    fun queue(id: String): GuideQueue? = queues.firstOrNull { it.id == id }
}
