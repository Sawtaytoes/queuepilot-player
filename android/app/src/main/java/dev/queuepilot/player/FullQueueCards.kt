package dev.queuepilot.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp

/** What a queue item's card draws, worded once from what the server sent. */
internal class QueueItemWords(pick: QueuePick, val picture: String, isTruncated: Boolean) {
    private val item = pick.item
    private val state = item.optString("state")
    val number = pick.number.toString()
    val title: String = QueueDetail.rowTitle(item)
    val collection: String = CollectionLine.of(pick.entry, item, isTruncated)
    val detail: String = QueueDetail.detail(item)
    val badge: String = QueueDetail.state(item)
    val progress: Float = QueueDetail.progress(item)
    val isWatched = state == "watched"
    val isNext = pick.isNext
    val isMovie = item.optString("type") != "episode"

    val spoken: String = buildString {
        append(pick.number).append(". ").append(QueueDetail.spoken(item)).append(". ")
        append(badge)
        val section = QueueDetail.section(item)
        if (section != null && section != badge) append(". ").append(section)
        if (collection.isNotEmpty()) append(". ").append(collection)
    }

    /** The state in words and an icon, so watched, in progress and next need no color. */
    val icon: Int? = when {
        isWatched -> R.drawable.lucide_circle_check
        isNext -> R.drawable.lucide_play
        state == "in_progress" || QueueDetail.section(item) != null -> R.drawable.lucide_clock
        item.optBoolean("isSpecial") -> R.drawable.lucide_sparkles
        else -> null
    }
}

/** The picture on a list row, whatever shape the picture has on the server. */
private val ROW_PICTURE = DpSize(112.dp, 63.dp)

/** 1A: one row per item, with a small square-cornered picture. */
@Composable
internal fun QueueItemRow(
    words: QueueItemWords,
    art: CardArt,
    isFocused: () -> Boolean,
    modifier: Modifier = Modifier
) {
    val fill = if (words.isNext) ViewColors.accentSurface else ViewColors.panel
    Row(
        modifier
            .fillMaxWidth()
            .viewFocusable(fill, TvTheme.RADIUS_LG.dp, isFocused)
            .padding(start = 12.dp, top = 10.dp, end = 16.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(40.dp), contentAlignment = Alignment.Center) {
            ViewText(words.number, 14, ViewColors.muted, isSpoken = false)
        }
        CardPicture(
            art,
            words.picture,
            240,
            ROW_PICTURE,
            Modifier.dimmed(words.isWatched, 0.5f).size(ROW_PICTURE),
            ViewColors.page
        )
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f).dimmed(words.isWatched, 0.6f)) {
            TitleLine(words.title, 17, maxLines = 1)
            CollectionName(words.collection, 13, maxLines = 1)
            Spacer(Modifier.height(6.dp))
            ViewText(words.detail, 13, ViewColors.muted, maxLines = 1, isSpoken = false)
            if (words.progress >= 0) {
                Spacer(Modifier.height(8.dp))
                ProgressLine(words.progress, Modifier.width(220.dp))
            }
        }
        Spacer(Modifier.width(14.dp))
        StateBadge(words, sidePad = 10, maxLines = 1)
    }
}

/** 1B: a picture card per item; watched cards stay in place, dimmed. */
@Composable
internal fun QueueItemTile(
    words: QueueItemWords,
    width: Int,
    art: CardArt,
    isFocused: () -> Boolean,
    modifier: Modifier = Modifier
) {
    val height = (if (words.isMovie) width * 3 / 2 else width * 9 / 16).dp
    PosterCard(width, isFocused, modifier) {
        Box(
            Modifier
                .dimmed(words.isWatched, 0.5f)
                .fillMaxWidth()
                .height(height)
                .background(ViewColors.panel)
        ) {
            CardPicture(
                art,
                words.picture,
                POSTER_WIDTH,
                DpSize(posterWidth(width), height),
                Modifier.matchParentSize()
            )
            ViewText(
                words.number,
                12,
                ViewColors.white,
                Modifier
                    .padding(start = 8.dp, top = 8.dp)
                    .viewShape(ViewColors.artLabel, 5.dp)
                    .padding(horizontal = 7.dp, vertical = 4.dp),
                isSpoken = false
            )
        }
        if (words.progress >= 0) {
            Spacer(Modifier.height(6.dp))
            ProgressLine(words.progress, Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(10.dp))
        CardWords(Modifier.dimmed(words.isWatched, 0.6f)) {
            TitleLine(words.title, 16, maxLines = 2)
            // A tile is narrow, and the place comes last, so a long name takes a third line.
            CollectionName(words.collection, 12, maxLines = 3)
            Spacer(Modifier.height(5.dp))
            ViewText(words.detail, 12, ViewColors.muted, maxLines = 2, isSpoken = false)
            Spacer(Modifier.height(8.dp))
            // A tile is narrow: "Next · 1 h 10 min left" takes a second line, and is never cut.
            StateBadge(words, sidePad = 8, maxLines = 2)
        }
    }
}

/** The item's name; the card's description says it too. */
@Composable
private fun TitleLine(title: String, size: Int, maxLines: Int) {
    ViewText(
        title,
        size,
        ViewColors.white,
        isTitle = true,
        maxLines = maxLines,
        isSpoken = false
    )
}

/** The collection the item comes from, right under its title; nothing for any other item. */
@Composable
private fun CollectionName(collection: String, size: Int, maxLines: Int) {
    if (collection.isEmpty()) return
    Spacer(Modifier.height(4.dp))
    ViewText(collection, size, ViewColors.white, maxLines = maxLines, isSpoken = false)
}

private fun Modifier.dimmed(isDimmed: Boolean, alpha: Float): Modifier =
    if (isDimmed) alpha(alpha) else this

@Composable
private fun StateBadge(words: QueueItemWords, sidePad: Int, maxLines: Int) {
    val ink = when {
        words.isNext -> ViewColors.onAccent
        words.isWatched -> ViewColors.muted
        else -> ViewColors.white
    }
    val fill = if (words.isNext) ViewColors.accentSolid else ViewColors.neutral
    val modifier =
        Modifier.viewShape(fill, 7.dp).padding(horizontal = sidePad.dp, vertical = 6.dp)
    if (words.icon == null) {
        ViewText(words.badge, 13, ink, modifier, maxLines = maxLines, isSpoken = false)
    } else {
        ViewIconText(words.icon, words.badge, 13, ink, modifier, maxLines, isSpoken = false)
    }
}

@Composable
private fun ProgressLine(fraction: Float, modifier: Modifier = Modifier) {
    Box(modifier.height(4.dp).viewShape(ViewColors.border, 2.dp)) {
        Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().viewShape(ViewColors.accent, 2.dp))
    }
}

/** An entry's name with its note at the right, on one bottom line. */
@Composable
internal fun QueueHeading(title: String, note: String, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().padding(top = 22.dp, bottom = 12.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        ViewText(title, 20, ViewColors.white, Modifier.weight(1f), isTitle = true)
        ViewText(note, 13, ViewColors.muted)
    }
}

@Composable
internal fun TonightLine(modifier: Modifier = Modifier) {
    ViewIconText(
        R.drawable.lucide_play,
        "TONIGHT'S LINEUP · STARTS AT YOUR NEXT ITEM",
        12,
        ViewColors.accent,
        modifier.padding(bottom = 10.dp)
    )
}

@Composable
internal fun LineupEndLine(note: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .padding(top = 10.dp, end = 14.dp, bottom = 18.dp)
            .fillMaxWidth()
            .viewShape(ViewColors.accentSurface, 9.dp, ViewColors.accentBorder)
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        ViewText("Tonight's lineup ends here", 17, ViewColors.accent, isTitle = true)
        Spacer(Modifier.height(8.dp))
        ViewText(note, 14, ViewColors.muted)
    }
}
