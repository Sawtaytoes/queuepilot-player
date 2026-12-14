package dev.queuepilot.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GuideRequestsTest {
    private val rows = listOf("a", "b", "c", "d", "e", "f")

    private fun scheduler(): GuideScheduler = GuideScheduler().apply {
        setOrder(rows)
        request(rows)
    }

    @Test
    fun threeRowsAreAskedForAtATimeInScreenOrder() {
        val guide = scheduler()
        val first = guide.next(emptySet())
        assertEquals(listOf("a", "b", "c"), first.map { it.id })
        assertTrue(guide.next(emptySet()).isEmpty())
        assertTrue(guide.finished(first[1]))
        assertEquals(listOf("d"), guide.next(emptySet()).map { it.id })
    }

    @Test
    fun theVisibleRowsGoFirst() {
        val guide = scheduler()
        assertEquals(listOf("e", "f", "a"), guide.next(setOf("e", "f")).map { it.id })
    }

    @Test
    fun aRowAskedAgainWhileItsRequestIsOutWaitsForTheAnswer() {
        val guide = scheduler()
        val first = guide.next(emptySet())
        // The row is asked for again, as when the viewer comes back to Home, while it is out.
        guide.request(listOf("a"))
        assertTrue(guide.isAsking("a"))
        assertTrue(guide.finished(first[1]))
        // A place is free, but "a" still has a request out, so the next row goes instead.
        assertEquals(listOf("d"), guide.next(emptySet()).map { it.id })
        // Its first answer shows; then it is sent again, ahead of the rows below it.
        assertTrue(guide.finished(first[0]))
        val again = guide.next(emptySet()).single()
        assertEquals("a", again.id)
        assertTrue(again.token > first[0].token)
    }

    @Test
    fun theNewestAnswerWinsAfterAClear() {
        val guide = GuideScheduler(maxInFlight = 3)
        guide.setOrder(listOf("a"))
        guide.request(listOf("a"))
        val older = guide.next(emptySet()).single()
        // The TV's profile changes: the row is asked for again at once.
        guide.clear()
        guide.request(listOf("a"))
        val newer = guide.next(emptySet()).single()
        // The newer answer arrives first and shows; the older one, arriving after it, does not.
        assertTrue(guide.finished(newer))
        assertFalse(guide.isAsking("a"))
        assertFalse(guide.finished(older))
        assertFalse(guide.isAsking("a"))
    }

    @Test
    fun aRequestSentBeforeAClearStillTakesAPlaceUntilItAnswers() {
        val guide = scheduler()
        val first = guide.next(emptySet())
        guide.clear()
        guide.request(rows)
        // Three requests are still out on the network, so nothing more is sent.
        assertTrue(guide.next(emptySet()).isEmpty())
        assertFalse(guide.finished(first[0]))
        assertEquals(listOf("a"), guide.next(emptySet()).map { it.id })
    }

    @Test
    fun aRowThatLeftTheScreenIsNotAskedFor() {
        val guide = scheduler()
        guide.setOrder(listOf("b", "d"))
        assertEquals(listOf("b", "d"), guide.next(emptySet()).map { it.id })
        guide.request(listOf("z"))
        assertTrue(guide.next(emptySet()).isEmpty())
    }

    @Test
    fun leavingHomeSendsNothingMore() {
        val guide = scheduler()
        val sent = guide.next(emptySet())
        guide.cancelWaiting()
        sent.forEach { guide.finished(it) }
        assertTrue(guide.next(emptySet()).isEmpty())
        assertFalse(guide.isAsking("d"))
    }

    @Test
    fun rowsAreReadAgainBeforeTheServerForgetsTheirSeed() {
        val fetched = 1_000_000L
        assertFalse(GuideFreshness.isStale(fetched, fetched + 8 * 60_000))
        assertTrue(GuideFreshness.isStale(fetched, fetched + 9 * 60_000))
        assertTrue(GuideFreshness.MAX_AGE_MS < 10 * 60_000)
    }

    @Test
    fun rowsToReadSkipsFreshLoadedAndFreshFailedRowsOnPeriodicRefresh() {
        val now = 2_000_000L
        val fresh = now - 60_000L
        val stale = now - GuideFreshness.MAX_AGE_MS
        val row = GuideRow("picks", null, "items", 0, GuideEnd.INFINITE, emptyList())
        val cells =
            mapOf(
                "fresh-loaded" to GuideCell.Loaded(row, fresh),
                "stale-loaded" to GuideCell.Loaded(row, stale),
                "fresh-failed" to GuideCell.Failed("err", fresh),
                "stale-failed" to GuideCell.Failed("err", stale),
                "saved" to GuideCell.Saved
            )
        val ids =
            listOf(
                "missing",
                "fresh-loaded",
                "stale-loaded",
                "fresh-failed",
                "stale-failed",
                "saved"
            )
        assertEquals(
            listOf("missing", "stale-loaded", "stale-failed", "saved"),
            GuideFreshness.rowsToRead(ids, cells, now, refreshAll = false)
        )
        assertEquals(ids, GuideFreshness.rowsToRead(ids, cells, now, refreshAll = true))
    }
}
