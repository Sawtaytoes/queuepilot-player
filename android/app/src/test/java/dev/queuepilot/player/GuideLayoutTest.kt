package dev.queuepilot.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GuideLayoutTest {
    private val minute = 60_000L
    private val now = 1_000_000_000L

    private fun episode(n: Int, show: String = "Orbit Nine", minutes: Long = 24) = GuideItem(
        title = "Part $n",
        type = "episode",
        show = show,
        season = 1,
        episode = n,
        durationMs = minutes * minute
    )

    private fun clock(ms: Long) = "+" + (ms - now) / minute

    /** Text fits when it has 8 dp a letter; a title needs 10. */
    private fun fits(text: String, isTitle: Boolean, room: Float) =
        text.length * (if (isTitle) 10f else 8f) <= room

    @Test
    fun blocksFollowOneAnotherOnTheFixedScale() {
        val plan = GuideLayout.plan(listOf(episode(1), episode(2, minutes = 45)), now)
        val first = plan.blocks[0]
        val second = plan.blocks[1]
        assertEquals(0f, first.x0)
        assertEquals(24 * GuideLayout.DP_PER_MINUTE, first.x1, 0.01f)
        assertEquals(first.x1, second.x0)
        assertEquals(now + 24 * minute, second.startMs)
        assertEquals(now + 69 * minute, plan.endMs)
        assertEquals(second.x1, plan.endX)
        // 2 h 47 min fill the timeline of a 1920-pixel screen: 1340 pixels, at 1.5 a dp.
        assertEquals(1340f / 1.5f, GuideLayout.widthOf(167 * minute + 30_000), 0.5f)
    }

    @Test
    fun aShortTitleIsDrawnAtTheMinimumAndPushesTheRowRight() {
        val cartoon = episode(1, minutes = 6)
        val plan = GuideLayout.plan(listOf(cartoon, episode(2)), now)
        assertEquals(GuideLayout.MIN_BLOCK, plan.blocks[0].x1)
        assertEquals(GuideLayout.MIN_BLOCK, plan.blocks[1].x0)
        // Its time stays its own: the next one still starts 6 minutes later.
        assertEquals(now + 6 * minute, plan.blocks[1].startMs)
    }

    @Test
    fun anItemInProgressShowsWhatIsLeft() {
        val resumed = episode(1).copy(offsetMs = 14 * minute)
        val plan = GuideLayout.plan(listOf(resumed), now)
        assertEquals(now + 10 * minute, plan.endMs)
        assertEquals(GuideLayout.MIN_BLOCK, plan.blocks[0].x1)
    }

    @Test
    fun scrollingBringsAFocusedBlockIntoView() {
        val plan = GuideLayout.plan((1..12).map { episode(it) }, now)
        val width = plan.blocks[0].x1
        val viewport = 900f
        // Already in view: nothing moves.
        assertEquals(0f, GuideLayout.offsetFor(plan, 3, 0f, viewport))
        // Cut at the right edge: it comes in whole.
        val seventh = plan.blocks[7]
        val offset = GuideLayout.offsetFor(plan, 7, 0f, viewport)
        assertEquals(seventh.x1 - viewport + 16f, offset, 0.01f)
        // Cut at the left edge: it comes in with the edge room before it.
        assertEquals(
            seventh.x0 - GuideLayout.EDGE,
            GuideLayout.offsetFor(plan, 7, seventh.x0 + 5, viewport),
            0.01f
        )
        // The first block puts the guide back at Now.
        assertEquals(0f, GuideLayout.offsetFor(plan, 0, 4 * width, viewport))
    }

    @Test
    fun theLastBlockBringsItsStopMarkerWhenTheyFit() {
        val plan = GuideLayout.plan((1..8).map { episode(it) }, now)
        val last = plan.blocks.last()
        val offset = GuideLayout.offsetFor(plan, 7, 0f, 900f)
        assertEquals(last.x1 + GuideLayout.STOP_WIDTH - 900f + 16f, offset, 0.01f)
    }

    @Test
    fun upAndDownLandOnTheBlockUnderTheFocusedOne() {
        val movie = GuideItem(title = "Glass City", type = "movie", durationMs = 98 * minute)
        val movies = GuideLayout.plan(listOf(movie, movie.copy(title = "Low Tide")), now)
        val episodes = GuideLayout.plan((1..10).map { episode(it) }, now)
        // From the fourth episode up to the movie row: still the first movie.
        val fourth = episodes.blocks[3]
        assertEquals(0, GuideLayout.under(movies, GuideLayout.anchor(fourth, 0f)))
        // From the second movie down: the episode under its left edge.
        val second = movies.blocks[1]
        val target = GuideLayout.under(episodes, GuideLayout.anchor(second, 0f))
        val hit = episodes.blocks[target]
        assertEquals(
            true,
            hit.x0 <= second.x0 + GuideLayout.ANCHOR && second.x0 + GuideLayout.ANCHOR <= hit.x1
        )
        // Past the end of a short row: its nearest block.
        val short = GuideLayout.plan(listOf(episode(1)), now)
        assertEquals(0, GuideLayout.under(short, 2000f))
        assertEquals(-1, GuideLayout.under(GuideLayout.plan(emptyList(), now), 10f))
        // After a sideways scroll the aim is the visible part of the block.
        assertEquals(500f + GuideLayout.ANCHOR, GuideLayout.anchor(movies.blocks[0], 500f))
    }

    @Test
    fun theFirstBlockOfARunNamesTheShowAndLaterOnesShorten() {
        val plan = GuideLayout.plan(
            (1..4).map {
                episode(it, show = "The Long Orbital Relay")
            },
            now
        )
        val first = GuideLayout.label(plan, 0, 0f, 900f, ::clock, ::fits)!!
        assertEquals("The Long Orbital Relay", first.title)
        assertEquals(2, first.titleLines)
        // 128 dp less padding leaves 106: "E1 · +0" fits, the episode title does not.
        assertEquals("E1 · +0", first.detail)
        // A later block whose show does not fit on one line reads "E2" over its time.
        val second = GuideLayout.label(plan, 1, 0f, 900f, ::clock, ::fits)!!
        assertEquals(BlockLabel("E2", 1, "+24", 0f), second)
    }

    @Test
    fun aLaterBlockNamesTheShowWhenItFits() {
        val plan = GuideLayout.plan((1..3).map { episode(it, show = "Kite") }, now)
        val second = GuideLayout.label(plan, 1, 0f, 900f, ::clock, ::fits)!!
        assertEquals("Kite", second.title)
        assertEquals(1, second.titleLines)
        assertEquals("E2 · +24", second.detail)
        // A name that differs only by spaces is the same show.
        val spaced = GuideLayout.plan(
            listOf(episode(1, show = "Kite "), episode(2, show = "Kite")),
            now
        )
        assertEquals(1, GuideLayout.label(spaced, 1, 0f, 900f, ::clock, ::fits)!!.titleLines)
    }

    @Test
    fun aWideEpisodeBlockAddsTheEpisodeTitle() {
        val plan = GuideLayout.plan(listOf(episode(7, show = "Harbor", minutes = 46)), now)
        assertEquals(
            "E7 · Part 7 · +0",
            GuideLayout.label(plan, 0, 0f, 900f, ::clock, ::fits)!!.detail
        )
    }

    @Test
    fun afterAScrollTheFirstVisibleBlockNamesTheShowAgain() {
        val plan = GuideLayout.plan(
            (1..8).map {
                episode(it, show = "The Long Orbital Relay")
            },
            now
        )
        val third = plan.blocks[2]
        // Scrolled so the second block is a sliver: the third is the first to show words.
        val offset = third.x0 - 20f
        assertNull(GuideLayout.label(plan, 1, offset, 900f, ::clock, ::fits))
        val label = GuideLayout.label(plan, 2, offset, 900f, ::clock, ::fits)!!
        assertEquals("The Long Orbital Relay", label.title)
        assertEquals(0f, label.inset)
        // Scrolled into the middle of a block: its words start at the visible edge.
        val middle = GuideLayout.label(plan, 3, plan.blocks[3].x0 + 30f, 900f, ::clock, ::fits)!!
        assertEquals("The Long Orbital Relay", middle.title)
        assertEquals(30f, middle.inset)
        assertEquals(3, GuideLayout.firstVisible(plan, plan.blocks[3].x0 + 30f))
    }

    @Test
    fun aMovieNamesItselfAndItsStartTime() {
        val movie = GuideItem(title = "Glass City", type = "movie", durationMs = 98 * minute)
        val plan = GuideLayout.plan(listOf(movie), now)
        assertEquals(
            BlockLabel("Glass City", 2, "+0", 0f),
            GuideLayout.label(plan, 0, 0f, 900f, ::clock, ::fits)
        )
    }

    @Test
    fun theStopMarkerWidensAndTitlesDropToOneLineAtLargerText() {
        assertEquals(GuideLayout.STOP_WIDTH, GuideLayout.stopWidth(1f), 0.01f)
        assertEquals(GuideLayout.STOP_WIDTH, GuideLayout.stopWidth(0.85f), 0.01f)
        assertEquals(GuideLayout.STOP_WIDTH * 1.3f, GuideLayout.stopWidth(1.3f), 0.01f)
        // A 59 dp room (a 68 dp row less 9 dp): about 40 + 18 dp fit at 1.0; 52 + 23 dp at 1.3
        // do not.
        assertEquals(2, GuideLayout.titleLines(40f, 18f, 59f))
        assertEquals(2, GuideLayout.titleLines(41f, 18f, 59f))
        assertEquals(1, GuideLayout.titleLines(52f, 23f, 59f))
    }

    @Test
    fun aLongBlockGrowsByNoMoreThanAShortOne() {
        assertEquals(1.04f, GuideLayout.lift(125f), 0.001f)
        assertEquals(8f, 636f * (GuideLayout.lift(636f) - 1f), 0.01f)
        assertEquals(1.04f, GuideLayout.lift(0f), 0.001f)
    }
}
