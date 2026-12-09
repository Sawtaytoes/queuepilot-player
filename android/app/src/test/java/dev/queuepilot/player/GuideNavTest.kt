package dev.queuepilot.player

import org.junit.Assert.assertEquals
import org.junit.Test

class GuideNavTest {
    private val minute = 60_000L
    private val now = 1_000_000_000L

    private fun episodes(count: Int, minutes: Long = 24) = (1..count).map {
        GuideItem(
            title = "Part $it",
            type = "episode",
            show = "Orbit Nine",
            season = 1,
            episode = it,
            durationMs = minutes * minute
        )
    }

    private val movie = GuideItem(title = "Glass City", type = "movie", durationMs = 98 * minute)

    /** Three rows: twelve episodes, two movies, and a row shown as one message cell. */
    private val rows = listOf(
        GuideNavRow("orbit", GuideLayout.plan(episodes(12), now)),
        GuideNavRow("films", GuideLayout.plan(listOf(movie, movie.copy(title = "Low Tide")), now)),
        GuideNavRow("locked", null)
    )

    private fun move(from: GuideFocus, key: GuideKey, offset: Float = 0f, tiles: Int = 2) =
        GuideNav.move(from, key, rows, offset, tiles)

    private fun to(target: GuideFocus) = GuideMove.To(target)

    @Test
    fun watchingIsAboveTheFirstRowAndLeftLeavesForTheRail() {
        assertEquals(to(GuideFocus.Head("orbit")), move(GuideFocus.Watch, GuideKey.DOWN))
        assertEquals(GuideMove.Stay, move(GuideFocus.Watch, GuideKey.UP))
        assertEquals(GuideMove.Pass, move(GuideFocus.Watch, GuideKey.LEFT))
        assertEquals(to(GuideFocus.Watch), move(GuideFocus.Head("orbit"), GuideKey.UP))
        assertEquals(to(GuideFocus.Watch), move(GuideFocus.Block("orbit", 5), GuideKey.UP))
        // With no queue at all, Watching still reaches Continue watching.
        assertEquals(
            to(GuideFocus.Tile(0)),
            GuideNav.move(GuideFocus.Watch, GuideKey.DOWN, emptyList(), 0f, 1)
        )
    }

    @Test
    fun rightFromANameReachesTheFirstVisibleBlock() {
        assertEquals(
            to(GuideFocus.Block("orbit", 0)),
            move(GuideFocus.Head("orbit"), GuideKey.RIGHT)
        )
        val scrolled = rows[0].plan!!.blocks[4].x0 + 10f
        assertEquals(
            to(GuideFocus.Block("orbit", 4)),
            move(GuideFocus.Head("orbit"), GuideKey.RIGHT, scrolled)
        )
        assertEquals(
            to(GuideFocus.Block("locked", 0)),
            move(GuideFocus.Head("locked"), GuideKey.RIGHT)
        )
        assertEquals(GuideMove.Pass, move(GuideFocus.Head("films"), GuideKey.LEFT))
    }

    @Test
    fun leftAndRightWalkARow() {
        assertEquals(
            to(GuideFocus.Block("orbit", 3)),
            move(GuideFocus.Block("orbit", 2), GuideKey.RIGHT)
        )
        assertEquals(GuideMove.Stay, move(GuideFocus.Block("orbit", 11), GuideKey.RIGHT))
        assertEquals(
            to(GuideFocus.Head("orbit")),
            move(GuideFocus.Block("orbit", 0), GuideKey.LEFT)
        )
        assertEquals(GuideMove.Stay, move(GuideFocus.Block("locked", 0), GuideKey.RIGHT))
    }

    @Test
    fun upAndDownMoveByTime() {
        // The fourth episode starts while the first movie plays: down, it is that movie.
        assertEquals(
            to(GuideFocus.Block("films", 0)),
            move(GuideFocus.Block("orbit", 3), GuideKey.DOWN)
        )
        // From the second movie up: the episode playing when it starts.
        val second = rows[1].plan!!.blocks[1]
        val episode = GuideLayout.under(rows[0].plan!!, second.x0 + GuideLayout.ANCHOR)
        assertEquals(
            to(GuideFocus.Block("orbit", episode)),
            move(GuideFocus.Block("films", 1), GuideKey.UP)
        )
        // A message row has one cell; from it, Up aims at the visible left edge.
        assertEquals(
            to(GuideFocus.Block("locked", 0)),
            move(GuideFocus.Block("films", 1), GuideKey.DOWN)
        )
        assertEquals(
            to(GuideFocus.Block("films", 0)),
            move(GuideFocus.Block("locked", 0), GuideKey.UP)
        )
    }

    @Test
    fun continueWatchingIsBelowTheLastRow() {
        assertEquals(to(GuideFocus.Tile(0)), move(GuideFocus.Block("locked", 0), GuideKey.DOWN))
        assertEquals(to(GuideFocus.Tile(0)), move(GuideFocus.Head("locked"), GuideKey.DOWN))
        assertEquals(GuideMove.Stay, move(GuideFocus.Head("locked"), GuideKey.DOWN, tiles = 0))
        assertEquals(to(GuideFocus.Block("locked", 0)), move(GuideFocus.Tile(1), GuideKey.UP))
        assertEquals(to(GuideFocus.Tile(1)), move(GuideFocus.Tile(0), GuideKey.RIGHT))
        assertEquals(GuideMove.Stay, move(GuideFocus.Tile(1), GuideKey.RIGHT))
        assertEquals(GuideMove.Pass, move(GuideFocus.Tile(0), GuideKey.LEFT))
    }

    @Test
    fun aPlaceWhoseQueueLeftReturnsToWatching() {
        assertEquals(to(GuideFocus.Watch), move(GuideFocus.Block("gone", 2), GuideKey.DOWN))
        assertEquals(to(GuideFocus.Watch), move(GuideFocus.Head("gone"), GuideKey.UP))
    }

    @Test
    fun goingToABlockScrollsTheTimelineAndAsksForFocus() {
        val state = GuideState()
        state.viewport = 900f
        state.queues = listOf(
            GuideQueue(
                "orbit",
                "Movies & Shows",
                "Ada",
                listOf("ada"),
                "picks",
                "",
                org.json.JSONObject()
            )
        )
        state.nowMs = now
        state.cells["orbit"] =
            GuideCell.Loaded(GuideRow("picks", 12, "items", 12, GuideEnd.LENGTH, episodes(12)), 0)
        val asked = state.focusAsked
        state.go(GuideFocus.Block("orbit", 9))
        val plan = state.plan("orbit")!!
        assertEquals(GuideLayout.offsetFor(plan, 9, 0f, 900f), state.offset)
        assertEquals(GuideFocus.Block("orbit", 9), state.focus)
        assertEquals(asked + 1, state.focusAsked)
        state.go(GuideFocus.Block("orbit", 0))
        assertEquals(0f, state.offset)
        assertEquals(GuideFocus.Block("orbit", 0), state.firstPlace())
    }

    private fun guide(): GuideState {
        val state = GuideState()
        state.queues = listOf("orbit", "films").map {
            GuideQueue(it, it, "Ada", listOf("ada"), "picks", "", org.json.JSONObject())
        }
        state.nowMs = now
        state.cells["orbit"] =
            GuideCell.Loaded(GuideRow("picks", 12, "items", 12, GuideEnd.LENGTH, episodes(12)), 0)
        return state
    }

    @Test
    fun aBlockThatIsGoneHandsFocusToTheNearestPlace() {
        val state = guide()
        assertEquals(true, state.has(GuideFocus.Block("orbit", 11)))
        // A new read shortens the row to four episodes: the ninth block is gone.
        state.cells["orbit"] =
            GuideCell.Loaded(GuideRow("picks", 4, "items", 4, GuideEnd.LENGTH, episodes(4)), 0)
        assertEquals(false, state.has(GuideFocus.Block("orbit", 8)))
        assertEquals(GuideFocus.Block("orbit", 3), state.nearest(GuideFocus.Block("orbit", 8)))
        // A row that fails keeps only its message cell.
        state.cells["orbit"] = GuideCell.Failed("Plex couldn't read this queue's library.", 0)
        assertEquals(GuideFocus.Block("orbit", 0), state.nearest(GuideFocus.Block("orbit", 3)))
        // A card past the end goes to the last card, and with none, to the last row.
        assertEquals(GuideFocus.Block("films", 0), state.nearest(GuideFocus.Tile(2)))
        assertEquals(GuideFocus.Block("orbit", 0), state.nearest(GuideFocus.Head("gone")))
    }

    @Test
    fun aFailedQueueListKeepsTheRowsAndMarksRowsNeverRead() {
        val state = guide()
        state.unreachable()
        assertEquals(true, state.cells["orbit"] is GuideCell.Loaded)
        assertEquals(GuideCell.Saved, state.cell("films"))
        assertEquals("QueuePilot couldn't be reached · rows may be out of date", state.notice)
    }
}
