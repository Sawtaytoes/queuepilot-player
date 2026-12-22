package dev.queuepilot.player

import dev.queuepilot.player.LibraryWindow.Later
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryWindowTest {
    private val columns = 5

    /** The titles [from] up to [until] of a listing. */
    private fun page(from: Int, until: Int) = JSONArray().apply {
        for (i in from until until) {
            put(JSONObject().put("key", "$i").put("title", "Film $i").put("type", "movie"))
        }
    }

    private fun LibraryWindow.read(total: Int, isSaved: Boolean = false): Later {
        val from = startLater()
        return later(page(from, minOf(from + pageSize, total)), total, isSaved)
    }

    private fun LibraryWindow.title(index: Int) = entry(index)?.title()

    @Test
    fun pagesFollowEachOtherUntilTheListingEnds() {
        val window = LibraryWindow(columns, 0)
        assertEquals(50, window.pageSize)
        assertEquals(Later.FIRST, window.read(120))
        assertEquals(Later.MORE, window.read(120))
        assertFalse(window.isComplete)
        assertEquals(Later.MORE, window.read(120))
        assertTrue(window.isComplete)
        assertEquals(0 to 120, window.start to window.end)
        assertEquals("Film 119", window.title(119))
        assertEquals(-1, window.startLater())
    }

    @Test
    fun oneReadOfEachEndRunsAtATime() {
        val window = LibraryWindow(columns, 100)
        assertEquals(100, window.startLater())
        assertEquals(-1, window.startLater())
        window.missedLater()
        assertEquals(100, window.startLater())
        window.later(page(100, 150), 400, false)
        assertEquals(50 until 100, window.startEarlier())
        assertNull(window.startEarlier())
    }

    @Test
    fun aListingWithoutATotalEndsAtAShortPage() {
        val window = LibraryWindow(columns, 0)
        window.startLater()
        window.later(page(0, 50), -1, false)
        assertFalse(window.isComplete)
        window.startLater()
        window.later(page(50, 63), -1, false)
        assertTrue(window.isComplete)
        assertEquals(63, window.end)
    }

    @Test
    fun aServerThatIgnoresPagingIsReadOnce() {
        val whole = LibraryWindow(columns, 0)
        whole.startLater()
        assertEquals(Later.FIRST, whole.later(page(0, 73), -1, false))
        assertTrue(whole.isComplete)

        // Exactly one page long: only the next answer shows that it is the same page again.
        val same = LibraryWindow(columns, 0)
        same.startLater()
        same.later(page(0, 50), -1, false)
        same.startLater()
        assertEquals(Later.REPEAT, same.later(page(0, 50), -1, false))
        assertTrue(same.isComplete)
        assertEquals(50, same.end)
    }

    @Test
    fun anEmptyLibraryAndAPlacePastItsEnd() {
        val empty = LibraryWindow(columns, 0)
        empty.startLater()
        assertEquals(Later.EMPTY, empty.later(JSONArray(), 0, false))

        val shrunk = LibraryWindow(columns, 200)
        shrunk.startLater()
        assertEquals(Later.RESTART, shrunk.later(JSONArray(), 40, false))
        assertEquals(0, shrunk.startLater())
        assertEquals(Later.FIRST, shrunk.later(page(0, 40), 40, false))
    }

    @Test
    fun earlierPagesJoinTheTopAndStopAtTheFirstTitle() {
        val window = LibraryWindow(columns, 70)
        window.read(400)
        val first = window.startEarlier()!!
        assertEquals(20 until 70, first)
        assertTrue(window.isTopHeld)
        assertTrue(window.earlier(page(20, 70), first))
        val second = window.startEarlier()!!
        assertEquals(0 until 20, second)
        assertTrue(window.earlier(page(0, 20), second))
        assertEquals(0, window.start)
        assertNull(window.startEarlier())
        assertFalse(window.isTopHeld)
        for (i in 0 until window.end) assertEquals("Film $i", window.title(i))
    }

    @Test
    fun anEarlierPageOfTheWrongSizeIsLeftOutAndUpIsFree() {
        val window = LibraryWindow(columns, 50)
        window.read(400)
        val asked = window.startEarlier()!!
        assertFalse(window.earlier(page(0, 30), asked))
        assertEquals(50, window.start)
        assertFalse(window.isTopHeld)
        assertEquals(asked, window.startEarlier())
        assertTrue(window.isTopHeld)
        window.missedEarlier()
        assertFalse(window.isTopHeld)
    }

    @Test
    fun aSavedPageMarksTheWholeWindow() {
        val window = LibraryWindow(columns, 0)
        window.read(120)
        assertFalse(window.isCached)
        window.read(120, isSaved = true)
        window.read(120)
        assertTrue(window.isCached)
    }

    @Test
    fun readingStartsThreeRowsBeforeEitherEnd() {
        val window = LibraryWindow(columns, 50)
        window.read(400)
        assertFalse(window.needsLater(84))
        assertTrue(window.needsLater(85))
        assertTrue(window.needsEarlier(64))
        assertFalse(window.needsEarlier(65))
    }

    @Test
    fun aRememberedTitleIsFoundByNameAtItsOwnPlaceFirst() {
        val window = LibraryWindow(columns, 0)
        window.startLater()
        val twins = page(0, 10)
        twins.put(7, JSONObject(twins.getJSONObject(2).toString()))
        window.later(twins, 10, false)
        val spoken = LibraryWindow.spoken(window.entry(2)!!)
        assertEquals(7, window.find(spoken, 7))
        assertEquals(2, window.find(spoken, 5))
        assertEquals(-1, window.find("Film 99", 5))
        assertEquals(-1, window.find("", 5))
    }

    @Test
    fun rowsStartAtTheWindowAndTheLastOneMayBeShort() {
        val window = LibraryWindow(columns, 10)
        assertEquals(
            listOf(10 until 15, 15 until 20, 20 until 22),
            window.rows(10, 22)
        )
        assertEquals(emptyList<IntRange>(), window.rows(10, 10))
    }
}
