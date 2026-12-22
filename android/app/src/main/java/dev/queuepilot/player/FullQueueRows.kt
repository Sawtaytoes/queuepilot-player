package dev.queuepilot.player

import org.json.JSONArray
import org.json.JSONObject

/** One item on a queue's page; [id] is its place on the page and [number] the number it shows. */
internal class QueuePick(
    val id: Int,
    val entry: JSONObject,
    val item: JSONObject,
    val number: Int
) {
    val isNext: Boolean get() = item.optBoolean("isNext")
}

/** One line of a queue's page, top to bottom. */
internal sealed interface QueueLine {
    /** An entry's name, or "Up next", with its note at the right. */
    data class Heading(val title: String, val note: String) : QueueLine

    /** The words over the next item in the list layout. */
    data object Tonight : QueueLine

    /** The line after the last item of tonight's lineup, with the lineup's length. */
    data class LineupEnd(val lengthMs: Long) : QueueLine

    /** What an empty page says. */
    data class Note(val text: String) : QueueLine

    /** Items side by side. [isFirst] is a page that starts with items, not with a heading. */
    class Items(val picks: List<QueuePick>, val isFirst: Boolean) : QueueLine
}

/**
 * The lines of a queue's page: Up next or the whole queue, in the layout the server chose. This
 * only orders what the server sent; [FullQueueItems] draws it.
 */
internal object FullQueueRows {
    fun isGrid(full: JSONObject): Boolean = full.optString("layout") == "grid"

    /**
     * The whole queue.
     *
     * THE GRID IS ONE WRAPPING GRID (decision 2026-10-23, item 5). Items flow across entries into
     * shared rows of posters, [columns] to a row. Only an entry with more than one item gets a
     * heading, and only a heading or the lineup line starts a new row; the next item is marked by
     * its own "Next" badge, not by a line that breaks the row. One poster per row was the defect:
     * every one-movie entry drew its own heading and its own row. The list layout keeps one
     * compact row per item, under every entry's heading.
     */
    fun whole(full: JSONObject, isWatchedShown: Boolean, columns: Int): List<QueueLine> {
        val isGrid = isGrid(full)
        val entries = full.optJSONArray("entries") ?: JSONArray()
        val end =
            full.optJSONObject("lineup")?.takeUnless { it.isNull("endPosition") }
                ?.optInt("endPosition", -1) ?: -1
        // The same estimate as Up next: every lineup item, each from where its playback starts.
        val lineupEnd = QueueLine.LineupEnd(UpNext.remainingMs(UpNext.of(full)))
        var isEndPlaced = end < 0
        val lines = Lines(if (isGrid) columns else 1)
        for (e in 0 until entries.length()) {
            val entry = entries.optJSONObject(e) ?: continue
            val visible =
                objects(entry.optJSONArray("items")).filter {
                    isGrid || isWatchedShown || it.optString("state") != "watched"
                }
            if (visible.isEmpty()) continue
            val hasHeading = !isGrid || visible.size > 1
            if (hasHeading) {
                lines.add(
                    QueueLine.Heading(
                        QueueDetail.text(entry, "title"),
                        QueueDetail.entryNote(entry, e, entries.length())
                    )
                )
            }
            for (item in visible) {
                val position = item.optInt("position")
                if (!isEndPlaced && position > end) {
                    lines.add(lineupEnd)
                    isEndPlaced = true
                }
                if (item.optBoolean("isNext") && !isGrid) lines.add(QueueLine.Tonight)
                lines.add(entry, item, position + 1)
                if (!isEndPlaced && position == end) {
                    lines.add(lineupEnd)
                    isEndPlaced = true
                }
            }
            // A headed entry owns its rows, so whatever follows it starts below it.
            if (hasHeading) lines.endRow()
        }
        if (lines.count == 0) {
            lines.add(
                QueueLine.Note(
                    if (entries.length() == 0) {
                        "This queue has no items yet."
                    } else {
                        "Every item in this queue is watched."
                    }
                )
            )
        } else if (!isEndPlaced) {
            lines.add(lineupEnd)
        }
        return lines.done()
    }

    /**
     * Up next: tonight's lineup in play order, numbered in that order, with no entry headings
     * because a shuffled lineup moves between entries.
     */
    fun upNext(full: JSONObject, picks: List<UpNext.Pick>, columns: Int): List<QueueLine> {
        val lines = Lines(if (isGrid(full)) columns else 1)
        lines.add(
            QueueLine.Heading("Up next", UpNext.note(picks, full.optBoolean("isLineupShuffled")))
        )
        if (picks.isEmpty()) {
            lines.add(QueueLine.Note(UpNext.emptyNote(full)))
            return lines.done()
        }
        picks.forEachIndexed { index, pick -> lines.add(pick.entry(), pick.item(), index + 1) }
        lines.add(QueueLine.LineupEnd(UpNext.remainingMs(picks)))
        return lines.done()
    }

    /** The items of [lines] in order. */
    fun picks(lines: List<QueueLine>): List<QueuePick> =
        lines.flatMap { (it as? QueueLine.Items)?.picks.orEmpty() }

    /** The item to focus: the one chosen last, named by [ratingKey], else the next one. */
    fun focus(lines: List<QueueLine>, ratingKey: String): QueuePick? {
        val picks = picks(lines)
        return picks.firstOrNull {
            ratingKey.isNotEmpty() && ratingKey == QueueDetail.text(it.item, "ratingKey")
        } ?: picks.lastOrNull { it.isNext }
    }

    private fun objects(list: JSONArray?): List<JSONObject> =
        (0 until (list?.length() ?: 0)).mapNotNull { list?.optJSONObject(it) }

    /** Collects lines, and fills each row of items until it is full or another line ends it. */
    private class Lines(private val columns: Int) {
        private val lines = ArrayList<QueueLine>()
        private var row = ArrayList<QueuePick>()
        var count = 0
            private set

        fun add(line: QueueLine) {
            endRow()
            lines.add(line)
        }

        fun add(entry: JSONObject, item: JSONObject, number: Int) {
            if (row.size == columns) endRow()
            row.add(QueuePick(count++, entry, item, number))
        }

        fun endRow() {
            if (row.isEmpty()) return
            lines.add(QueueLine.Items(row, isFirst = lines.isEmpty()))
            row = ArrayList()
        }

        fun done(): List<QueueLine> {
            endRow()
            return lines
        }
    }
}
