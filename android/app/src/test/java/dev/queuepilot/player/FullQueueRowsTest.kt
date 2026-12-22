package dev.queuepilot.player

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FullQueueRowsTest {
    private var position = 0

    private fun item(key: String, state: String = "unwatched", lineupIndex: Int? = null) =
        JSONObject()
            .put("ratingKey", key)
            .put("type", "movie")
            .put("state", state)
            .put("isNext", lineupIndex == 0)
            .put("position", position++)
            .put("durationMs", 6_000_000)
            .put("lineupIndex", lineupIndex ?: JSONObject.NULL)

    private fun entry(title: String, vararg items: JSONObject) =
        JSONObject().put("title", title).put("items", JSONArray(items.toList()))

    private fun full(layout: String, end: Int?, vararg entries: JSONObject) = JSONObject()
        .put("layout", layout)
        .put("lineup", JSONObject().put("endPosition", end ?: JSONObject.NULL))
        .put("entries", JSONArray(entries.toList()))

    /** One word per line: a heading's title, "tonight", "end", or the keys and numbers of a row. */
    private fun words(lines: List<QueueLine>) = lines.map { line ->
        when (line) {
            is QueueLine.Heading -> line.title

            QueueLine.Tonight -> "tonight"

            is QueueLine.LineupEnd -> "end"

            is QueueLine.Note -> line.text

            is QueueLine.Items ->
                line.picks.joinToString(" ") { "${it.number}${it.item.optString("ratingKey")}" }
        }
    }

    private fun films() = arrayOf(
        entry("One", item("a", "watched")),
        entry("Two", item("b", lineupIndex = 0)),
        entry("Three", item("c", lineupIndex = 1)),
        entry("Four", item("d")),
        entry("Five", item("e"))
    )

    @Test
    fun theGridFlowsAcrossEntriesAndOnlyTheLineupLineBreaksARow() {
        val lines = FullQueueRows.whole(full("grid", 2, *films()), false, columns = 3)
        assertEquals(listOf("1a 2b 3c", "end", "4d 5e"), words(lines))
        assertEquals(true, (lines[0] as QueueLine.Items).isFirst)
        assertEquals(false, (lines[2] as QueueLine.Items).isFirst)
        assertEquals(12_000_000L, (lines[1] as QueueLine.LineupEnd).lengthMs)
    }

    @Test
    fun aGridEntryWithMoreItemsHasAHeadingAndItsOwnRows() {
        val full = full(
            "grid",
            null,
            entry("One", item("a")),
            entry("Show", item("b"), item("c"), item("d")),
            entry("Two", item("e"))
        )
        assertEquals(
            listOf("1a", "Show", "2b 3c", "4d", "5e"),
            words(FullQueueRows.whole(full, false, columns = 2))
        )
    }

    @Test
    fun theListHidesWatchedItemsAndMarksTheNextOne() {
        val full = full("list", 2, *films())
        assertEquals(
            listOf("Two", "tonight", "2b", "Three", "3c", "end", "Four", "4d", "Five", "5e"),
            words(FullQueueRows.whole(full, false, columns = 5))
        )
        assertEquals(
            listOf("One", "1a", "Two"),
            words(FullQueueRows.whole(full, true, columns = 5)).take(3)
        )
    }

    @Test
    fun aLineupThatEndsAtAHiddenItemStillGetsItsLine() {
        val hidden = full(
            "list",
            1,
            entry("Show", item("a"), item("b", "watched"), item("c"))
        )
        assertEquals(
            listOf("Show", "1a", "end", "3c"),
            words(FullQueueRows.whole(hidden, false, columns = 5))
        )
        position = 0
        val last = full("list", 1, entry("Show", item("a"), item("b", "watched")))
        assertEquals(
            listOf("Show", "1a", "end"),
            words(FullQueueRows.whole(last, false, columns = 5))
        )
    }

    @Test
    fun anEmptyQueueSaysWhy() {
        assertEquals(
            listOf("This queue has no items yet."),
            words(FullQueueRows.whole(full("list", null), false, columns = 5))
        )
        val watched = full("list", 0, entry("One", item("a", "watched")))
        assertEquals(
            listOf("Every item in this queue is watched."),
            words(FullQueueRows.whole(watched, false, columns = 5))
        )
    }

    @Test
    fun upNextIsNumberedInPlayOrderUnderOneHeading() {
        val full = full("grid", 3, *films())
        val picks = UpNext.of(full)
        assertEquals(
            listOf("Up next", "1b 2c", "end"),
            words(FullQueueRows.upNext(full, picks, columns = 5))
        )
        assertEquals(
            listOf("Up next", UpNext.emptyNote(full)),
            words(FullQueueRows.upNext(full, emptyList(), columns = 5))
        )
    }

    @Test
    fun focusGoesToTheItemChosenLastThenToTheNextOne() {
        val lines = FullQueueRows.whole(full("grid", 2, *films()), false, columns = 3)
        assertEquals("d", FullQueueRows.focus(lines, "d")?.item?.optString("ratingKey"))
        assertEquals("b", FullQueueRows.focus(lines, "gone")?.item?.optString("ratingKey"))
        assertEquals("b", FullQueueRows.focus(lines, "")?.item?.optString("ratingKey"))
        assertEquals(listOf(0, 1, 2, 3, 4), FullQueueRows.picks(lines).map { it.id })
        val none = FullQueueRows.whole(full("list", null, entry("One", item("z"))), false, 5)
        assertNull(FullQueueRows.focus(none, ""))
    }
}
