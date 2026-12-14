package dev.queuepilot.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The stop marker's words agree with their number, fit its width, and no edge cuts it. */
class GuideMarkerTest {
    private val minute = 60_000L
    private val now = 1_000_000_000L

    private fun episode(n: Int) = GuideItem(
        title = "Part $n",
        type = "episode",
        show = "Orbit Nine",
        season = 1,
        episode = n,
        durationMs = 24 * minute
    )

    private val movie = GuideItem(title = "Glass City", type = "movie", durationMs = 98 * minute)

    private fun row(
        end: GuideEnd,
        items: List<GuideItem>,
        count: Int = items.size,
        length: Int? = count,
        unit: String = "items"
    ) = GuideRow("picks", length, unit, count, end, items)

    private fun title(end: GuideEnd, items: List<GuideItem>, count: Int, unit: String = "items") =
        GuideText.marker(row(end, items, count, count, unit), "9:52 PM").title

    @Test
    fun aSittingThatStopsCountsInTheRightNumber() {
        assertEquals("Stops after this movie", title(GuideEnd.LENGTH, listOf(movie), 1))
        assertEquals("Stops after 4 movies", title(GuideEnd.LENGTH, listOf(movie), 4))
        assertEquals("Stops after this episode", title(GuideEnd.LENGTH, listOf(episode(1)), 1))
        assertEquals("Stops after 2 episodes", title(GuideEnd.LENGTH, listOf(episode(1)), 2))
        val mixed = listOf(episode(1), movie)
        assertEquals("Stops after 2 titles", title(GuideEnd.LENGTH, mixed, 2))
        assertEquals("Stops after 11 titles", title(GuideEnd.LENGTH, mixed, 11))
    }

    @Test
    fun theQueueEndCountsInTheRightNumber() {
        assertEquals("Queue ends after this movie", title(GuideEnd.QUEUE, listOf(movie), 1))
        assertEquals("Queue ends after 3 movies", title(GuideEnd.QUEUE, listOf(movie), 3))
        assertEquals("Queue ends after this episode", title(GuideEnd.QUEUE, listOf(episode(1)), 1))
        assertEquals("Queue ends after 21 episodes", title(GuideEnd.QUEUE, listOf(episode(1)), 21))
        val mixed = listOf(movie, episode(1))
        assertEquals("Queue ends after 2 titles", title(GuideEnd.QUEUE, mixed, 2))
    }

    @Test
    fun aSittingQueuePilotAddsToCountsInTheRightNumber() {
        assertEquals("Plays up to 1 movie", title(GuideEnd.MORE, listOf(movie), 1))
        assertEquals("Plays up to 4 movies", title(GuideEnd.MORE, listOf(movie), 4))
        assertEquals("Plays up to 1 episode", title(GuideEnd.MORE, listOf(episode(1)), 1))
        assertEquals("Plays up to 6 episodes", title(GuideEnd.MORE, listOf(episode(1)), 6))
        assertEquals("Plays up to 1 title", title(GuideEnd.MORE, listOf(movie), 1, "entries"))
        assertEquals("Plays up to 5 titles", title(GuideEnd.MORE, listOf(movie), 5, "entries"))
        val more = GuideText.marker(row(GuideEnd.MORE, listOf(movie), 1, 4), "")
        assertEquals(GuideMarker("Plays up to 4 movies", "More are added as it plays"), more)
        val unbounded = GuideText.marker(row(GuideEnd.MORE, listOf(movie), 1, null), "")
        assertEquals(GuideMarker("Keeps adding as it plays", "No length is set"), unbounded)
    }

    /**
     * Every line fits the marker's width whole: 240 dp, less its edge line, space, and icon,
     * leaves about 203 dp, enough for 30 letters of its title at the un-shrunk Compose ramp.
     */
    @Test
    fun everyMarkerLineIsShortEnoughToFitWhole() {
        val rows = listOf(listOf(movie), listOf(episode(1)), listOf(movie, episode(1)))
        val lines =
            GuideEnd.values().flatMap { end ->
                rows.flatMap { items ->
                    listOf(1, 2, 12, 99, 999).flatMap { n ->
                        listOf("items", "entries").flatMap { unit ->
                            listOf(n, null).map { length ->
                                GuideText.marker(row(end, items, n, length, unit), "12:59 PM")
                            }
                        }
                    }
                }
            }.flatMap { listOf(it.title, it.detail) }.distinct()
        val tooLong = lines.filter { it.length > 30 }
        assertTrue("Marker lines too long to fit whole: $tooLong", tooLong.isEmpty())
    }

    @Test
    fun theMarkerFollowsTheLastBlockOnlyWhenItFitsWhole() {
        // Four episodes end at 512 dp; the marker needs STOP_WIDTH more.
        val plan = GuideLayout.plan((1..4).map { episode(it) }, now)
        assertEquals(512f, plan.endX, 0.01f)
        assertEquals(512f, GuideLayout.markerX(plan, 0f, 900f))
        // A view 700 dp wide would cut it at the right edge: it is not drawn at all.
        assertNull(GuideLayout.markerX(plan, 0f, 700f))
        val exact = plan.endX + GuideLayout.STOP_WIDTH - 700f
        // Scrolled right past the exact edge, it fits whole again.
        assertEquals(512f, GuideLayout.markerX(plan, exact + 8f, 700f))
        // Exactly at the right edge still counts as whole.
        assertEquals(512f, GuideLayout.markerX(plan, exact, 700f))
    }

    @Test
    fun aRowThatEndedLeftOfTheViewKeepsItsMarkerAtTheLeftEdge() {
        val plan = GuideLayout.plan((1..4).map { episode(it) }, now)
        // The row's end is 88 dp left of the view: the marker starts at the view's left edge,
        // never cut by it.
        assertEquals(600f, GuideLayout.markerX(plan, 600f, 900f))
        assertEquals(3000f, GuideLayout.markerX(plan, 3000f, 900f))
        // A view narrower than the marker never draws it.
        assertNull(GuideLayout.markerX(plan, 600f, 200f))
        // A row with no blocks has no marker; its message fills the row.
        assertNull(GuideLayout.markerX(GuideLayout.plan(emptyList(), now), 0f, 900f))
    }

    @Test
    fun focusingTheLastBlockBringsItsMarkerInWhole() {
        // A short movie and a long one end at 763 dp in an 893 dp view, so the marker does not fit
        // until the last block's focus scrolls the guide.
        val long = movie.copy(durationMs = 105 * minute)
        val plan = GuideLayout.plan(listOf(movie.copy(durationMs = 38 * minute), long), now)
        assertNull(GuideLayout.markerX(plan, 0f, 893f))
        val offset = GuideLayout.offsetFor(plan, 1, 0f, 893f)
        assertEquals(plan.endX, GuideLayout.markerX(plan, offset, 893f))
    }

    @Test
    fun rightOnALongLastBlockBringsItsMarkerIn() {
        // A 150-minute film is 800 dp: with the marker, wider than a 734 dp view, so its focus
        // keeps its start in view and hides the marker.
        val plan = GuideLayout.plan(listOf(movie.copy(durationMs = 150 * minute)), now)
        assertEquals(0f, GuideLayout.offsetFor(plan, 0, 0f, 734f))
        assertNull(GuideLayout.markerX(plan, 0f, 734f))
        // Right brings the marker in whole at the right edge.
        val offset = GuideLayout.offsetForMarker(plan, 0f, 734f)!!
        assertEquals(800f + GuideLayout.STOP_WIDTH - 734f + 4 * GuideLayout.GAP, offset, 0.01f)
        assertEquals(800f, GuideLayout.markerX(plan, offset, 734f))
        // Once it is whole, Right has nothing more to show.
        assertNull(GuideLayout.offsetForMarker(plan, offset, 734f))
        // A view narrower than the marker never scrolls for it.
        assertNull(GuideLayout.offsetForMarker(plan, 0f, 200f))
    }
}
