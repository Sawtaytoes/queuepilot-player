package dev.queuepilot.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PageNavTest {
    /** A heading, two full rows, a heading, and a short last row. */
    private val sizes = listOf(0, 5, 5, 0, 2)

    private fun move(row: Int, column: Int, key: PageKey) =
        PageNav.move(PagePlace(row, column), key, sizes)

    private fun to(row: Int, column: Int) = PageMove.To(PagePlace(row, column))

    @Test
    fun upAndDownKeepTheColumnAndStepOverHeadings() {
        assertEquals(to(2, 3), move(1, 3, PageKey.DOWN))
        assertEquals(to(1, 3), move(2, 3, PageKey.UP))
        assertEquals(to(4, 1), move(2, 1, PageKey.DOWN))
        assertEquals(to(2, 1), move(4, 1, PageKey.UP))
    }

    @Test
    fun aShorterRowTakesItsLastCard() {
        assertEquals(to(4, 1), move(2, 4, PageKey.DOWN))
    }

    @Test
    fun heldDownNeverLeavesItsColumnHoweverManyRowsAreLoaded() {
        val rows = List(200) { 5 }
        var place = PagePlace(0, 3)
        repeat(199) {
            place = (PageNav.move(place, PageKey.DOWN, rows) as PageMove.To).place
            assertEquals(3, place.column)
        }
        assertEquals(199, place.row)
        assertEquals(PageMove.End, PageNav.move(place, PageKey.DOWN, rows))
    }

    @Test
    fun theEdgesLeaveTheCards() {
        assertEquals(PageMove.Leave, move(1, 0, PageKey.LEFT))
        assertEquals(PageMove.Leave, move(1, 4, PageKey.RIGHT))
        assertEquals(PageMove.Leave, move(1, 2, PageKey.UP))
        assertEquals(PageMove.Leave, move(4, 1, PageKey.RIGHT))
        assertEquals(PageMove.End, move(4, 1, PageKey.DOWN))
    }

    @Test
    fun leftAndRightStayInTheRow() {
        assertEquals(to(1, 2), move(1, 1, PageKey.RIGHT))
        assertEquals(to(1, 0), move(1, 1, PageKey.LEFT))
    }

    @Test
    fun aPageThatShrankHasNoPlaceToGo() {
        assertEquals(PageMove.Leave, move(9, 0, PageKey.RIGHT))
        assertEquals(PageMove.End, move(9, 0, PageKey.DOWN))
        assertEquals(to(4, 0), move(9, 0, PageKey.UP))
    }

    @Test
    fun scrollingIsTheShortestWayAndNoneWhenTheCardShows() {
        assertEquals(0, PageNav.reveal(100, 500, 1000))
        assertEquals(200, PageNav.reveal(800, 1200, 1000))
        assertEquals(-150, PageNav.reveal(-150, 250, 1000))
    }

    @Test
    fun aCardTallerThanTheScreenShowsTheEdgeFocusCameTo() {
        assertEquals(50, PageNav.reveal(50, 1300, 1000))
        assertEquals(-1100, PageNav.reveal(-1300, -100, 1000))
        assertEquals(0, PageNav.reveal(-100, 1100, 1000))
    }

    @Test
    fun downFromAToolGoesToTheCardUnderIt() {
        val cards = List(5) { PageRect(100 + it * 300, 400, 380 + it * 300, 800) }
        val tool = PageRect(720, 200, 900, 260)
        assertEquals(2, PageNav.nearest(tool, PageKey.DOWN, cards))
        assertEquals(-1, PageNav.nearest(tool, PageKey.UP, cards))
    }

    @Test
    fun upFromACardPrefersTheViewStraightAbove() {
        val card = PageRect(1300, 400, 1580, 800)
        val nearButAside = PageRect(100, 330, 300, 390)
        val above = PageRect(1200, 200, 1400, 260)
        assertEquals(1, PageNav.nearest(card, PageKey.UP, listOf(nearButAside, above)))
        assertEquals(0, PageNav.nearest(card, PageKey.UP, listOf(nearButAside)))
    }

    @Test
    fun leftFromTheLetterBarGoesToTheCardInItsBeam() {
        val letter = PageRect(1800, 500, 1840, 540)
        val cards = listOf(PageRect(1300, 0, 1580, 350), PageRect(1300, 400, 1580, 800))
        assertEquals(1, PageNav.nearest(letter, PageKey.LEFT, cards))
    }
}
