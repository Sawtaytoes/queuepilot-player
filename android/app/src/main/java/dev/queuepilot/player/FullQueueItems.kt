package dev.queuepilot.player

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.json.JSONObject

/**
 * The items of a queue page, Up next or the whole queue, on its [LazyPage]: list rows and grid
 * tiles with their watched, in-progress, and next badges.
 */
@androidx.media3.common.util.UnstableApi
internal class FullQueueItems(private val host: MainActivity) {
    /**
     * Draws every entry and its items. Returns the card to focus: the item chosen last, or the
     * next item; null for neither.
     */
    fun drawFullQueueItems(full: JSONObject, queue: JSONObject, page: LazyPage): Int? {
        val lines = FullQueueRows.whole(full, host.isWatchedShown, host.columns(COLUMNS))
        draw(lines, full, queue, page)
        return FullQueueRows.focus(lines, host.fullQueueFocus)?.id
    }

    /**
     * Draws Up next. Returns the card to focus: the item chosen last, or the next item, or the
     * first one; null when it has none.
     */
    fun drawUpNext(
        full: JSONObject,
        queue: JSONObject,
        picks: List<UpNext.Pick>,
        page: LazyPage
    ): Int? {
        val lines = FullQueueRows.upNext(full, picks, host.columns(COLUMNS))
        draw(lines, full, queue, page)
        return (
            FullQueueRows.focus(lines, host.fullQueueFocus)
                ?: FullQueueRows.picks(lines).firstOrNull()
            )?.id
    }

    private fun draw(lines: List<QueueLine>, full: JSONObject, queue: JSONObject, page: LazyPage) {
        val art = ServerCardArt(host)
        val rows = ArrayList<PageRow>()
        lines.forEachIndexed { index, line ->
            val key = "line:$index"
            when (line) {
                is QueueLine.Heading ->
                    rows += PageRow.Block(key) { QueueHeading(line.title, line.note) }

                QueueLine.Tonight -> rows += PageRow.Block(key) { TonightLine() }

                is QueueLine.LineupEnd -> {
                    val note = QueueDetail.lineupNote(full, line.lengthMs)
                    rows += PageRow.Block(key) { LineupEndLine(note) }
                }

                is QueueLine.Note ->
                    rows += PageRow.Block(key) { ViewText(line.text, 17, ViewColors.muted) }

                is QueueLine.Items -> {
                    if (line.isFirst) {
                        rows +=
                            PageRow.Block("$key:gap") {
                                Spacer(Modifier.fillMaxWidth().height(22.dp))
                            }
                    }
                    rows += items(key, line, full, queue, page, art)
                }
            }
        }
        page.show(rows)
    }

    private fun items(
        key: String,
        line: QueueLine.Items,
        full: JSONObject,
        queue: JSONObject,
        page: LazyPage,
        art: CardArt
    ): PageRow.Cards {
        val isGrid = FullQueueRows.isGrid(full)
        val isTruncated = full.optBoolean("isTruncated")
        val width = host.itemWidth(host.columns(COLUMNS))
        val cards =
            line.picks.map { pick ->
                val words = QueueItemWords(pick, picture(pick.item), isTruncated)
                val open = {
                    page.focusCard(pick.id, isFromTouch = true)
                    host.itemPanel.queueItemPanel(full, pick.entry, pick.item, queue)
                }
                PageCard(pick.id, words.spoken, open) { modifier, isFocused ->
                    if (isGrid) {
                        QueueItemTile(words, width, art, isFocused, modifier)
                    } else {
                        QueueItemRow(words, art, isFocused, modifier)
                    }
                }
            }
        return PageRow.Cards(key, cards, if (isGrid) GRID_GAP else LIST_GAP)
    }

    /** The item's own picture from its server; items on another server keep the plain tile. */
    private fun picture(item: JSONObject): String {
        val profile = host.profile ?: return ""
        val server = QueueDetail.text(item, "serverId")
        if (server.isNotEmpty() && server != profile.optString("serverId")) return ""
        val art = item.optJSONObject("artwork")
        return listOf("thumb", "parentThumb", "grandparentThumb")
            .map { QueueDetail.text(art, it) }.firstOrNull { it.isNotEmpty() }.orEmpty()
    }

    private companion object {
        /** Grid columns at 100% Display size. */
        const val COLUMNS = 5

        /** Between two rows, in dp. */
        const val GRID_GAP = 18
        const val LIST_GAP = 8
    }
}
