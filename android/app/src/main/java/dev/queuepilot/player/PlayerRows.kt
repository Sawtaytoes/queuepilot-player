package dev.queuepilot.player

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text

private enum class RowKind {
    Chapters,
    UpNext,
    Cast
}

/**
 * Down-to-reveal stacked rows below the timeline:
 * 1. Chapters (with current chapter focused first)
 * 2. Up next (upcoming queue items right below Chapters)
 * 3. Cast & X-Ray (actors and crew)
 *
 * Pressing Up from the topmost visible row closes the rows and returns focus to the transport bar.
 */
@Composable
internal fun PlayerRows(
    state: PlayerOsdState,
    callbacks: PlayerOsdCallbacks,
    modifier: Modifier = Modifier
) {
    val activeRows =
        remember(state.chapters.size, state.upNext.size, state.cast.size) {
            buildList {
                if (state.chapters.isNotEmpty()) add(RowKind.Chapters)
                if (state.upNext.isNotEmpty()) add(RowKind.UpNext)
                if (state.cast.isNotEmpty()) add(RowKind.Cast)
            }
        }
    if (activeRows.isEmpty()) return
    val firstFocus = remember(activeRows) { FocusRequester() }
    val currentChapterIndex =
        remember(state.chapters, state.positionMs) {
            state.chapters.indexOfLast { it.startMs <= state.positionMs }.coerceAtLeast(0)
        }
    val topRow = activeRows.first()
    val upFromTop = Modifier.onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
            callbacks.onCloseRows()
            true
        } else {
            false
        }
    }
    LazyColumn(
        modifier = modifier
            .fillMaxWidth()
            .height(214.dp)
            .onFocusChanged { if (it.hasFocus) state.focusZone = FocusZone.Rows },
        contentPadding = PaddingValues(top = 6.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        for (kind in activeRows) {
            val isFirstRow = kind == topRow
            when (kind) {
                RowKind.Chapters -> item(key = "chapters") {
                    ChaptersRow(
                        chapters = state.chapters,
                        currentIndex = currentChapterIndex,
                        positionMs = state.positionMs,
                        durationMs = state.durationMs,
                        callbacks = callbacks,
                        initialFocus = if (isFirstRow) firstFocus else null,
                        modifier = if (isFirstRow) upFromTop else Modifier
                    )
                }

                RowKind.UpNext -> item(key = "up-next") {
                    UpNextRow(
                        items = state.upNext,
                        callbacks = callbacks,
                        initialFocus = if (isFirstRow) firstFocus else null,
                        modifier = if (isFirstRow) upFromTop else Modifier
                    )
                }

                RowKind.Cast -> item(key = "cast") {
                    CastRow(
                        cast = state.cast,
                        callbacks = callbacks,
                        initialFocus = if (isFirstRow) firstFocus else null,
                        modifier = if (isFirstRow) upFromTop else Modifier
                    )
                }
            }
        }
    }
    LaunchedEffect(activeRows) {
        try {
            firstFocus.requestFocus()
        } catch (_: IllegalStateException) {
        }
    }
}

@Composable
private fun ChaptersRow(
    chapters: List<PlayerChapterItem>,
    currentIndex: Int,
    positionMs: Long,
    durationMs: Long,
    callbacks: PlayerOsdCallbacks,
    initialFocus: FocusRequester?,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = maxOf(0, currentIndex - 1))
    val restorer = remember { FocusRequester() }
    Column(modifier.fillMaxWidth()) {
        RowHeader("CHAPTERS · ${chapters.size}")
        Spacer(Modifier.height(8.dp))
        LazyRow(
            state = listState,
            modifier = Modifier.fillMaxWidth().focusRestorer(initialFocus ?: restorer).focusGroup(),
            contentPadding = PaddingValues(horizontal = 48.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            itemsIndexed(chapters, key = { idx, c ->
                "${c.index}-${c.startMs}-$idx"
            }) { index, chapter ->
                val isCurrent = index == currentIndex
                val chapterEnd =
                    when {
                        chapter.endMs > chapter.startMs -> chapter.endMs
                        index + 1 < chapters.size -> chapters[index + 1].startMs
                        else -> durationMs
                    }
                val progress =
                    if (isCurrent && chapterEnd > chapter.startMs) {
                        (positionMs - chapter.startMs).toFloat() /
                            (chapterEnd - chapter.startMs).toFloat()
                    } else {
                        0f
                    }
                val cardMod =
                    when {
                        index == currentIndex && initialFocus != null -> Modifier.focusRequester(
                            initialFocus
                        )

                        index == currentIndex -> Modifier.focusRequester(restorer)

                        else -> Modifier
                    }
                ChapterRowCard(
                    chapter = chapter,
                    isCurrent = isCurrent,
                    progress = progress,
                    callbacks = callbacks,
                    onClick = { callbacks.onSelectChapter(chapter.startMs) },
                    modifier = cardMod
                )
            }
        }
    }
}

@Composable
private fun UpNextRow(
    items: List<PlayerUpNextItem>,
    callbacks: PlayerOsdCallbacks,
    initialFocus: FocusRequester?,
    modifier: Modifier = Modifier
) {
    val restorer = remember { FocusRequester() }
    Column(modifier.fillMaxWidth()) {
        RowHeader("UP NEXT · ${items.size}")
        Spacer(Modifier.height(8.dp))
        LazyRow(
            modifier = Modifier.fillMaxWidth().focusRestorer(initialFocus ?: restorer).focusGroup(),
            contentPadding = PaddingValues(horizontal = 48.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            itemsIndexed(items, key = { idx, item -> "${item.title}-$idx" }) { index, item ->
                val cardMod =
                    when {
                        index == 0 && initialFocus != null -> Modifier.focusRequester(initialFocus)
                        index == 0 -> Modifier.focusRequester(restorer)
                        else -> Modifier
                    }
                UpNextRowCard(
                    item = item,
                    callbacks = callbacks,
                    onClick = {
                        if (item.isFirst) {
                            callbacks.onNextQueueItem()
                        } else {
                            callbacks.onOpenFullQueue()
                        }
                    },
                    modifier = cardMod
                )
            }
        }
    }
}

@Composable
private fun CastRow(
    cast: List<PlayerCastItem>,
    callbacks: PlayerOsdCallbacks,
    initialFocus: FocusRequester?,
    modifier: Modifier = Modifier
) {
    val restorer = remember { FocusRequester() }
    Column(modifier.fillMaxWidth()) {
        RowHeader("CAST & X-RAY · ${cast.size}")
        Spacer(Modifier.height(8.dp))
        LazyRow(
            modifier = Modifier.fillMaxWidth().focusRestorer(initialFocus ?: restorer).focusGroup(),
            contentPadding = PaddingValues(horizontal = 48.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            itemsIndexed(cast, key = { idx, p -> "${p.name}-${p.role}-$idx" }) { index, person ->
                val cardMod =
                    when {
                        index == 0 && initialFocus != null -> Modifier.focusRequester(initialFocus)
                        index == 0 -> Modifier.focusRequester(restorer)
                        else -> Modifier
                    }
                CastRowCard(
                    person = person,
                    callbacks = callbacks,
                    onClick = { callbacks.onSelectCast(person) },
                    modifier = cardMod
                )
            }
        }
    }
}

@Composable
private fun RowHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.secondary,
        modifier = Modifier.padding(horizontal = 48.dp)
    )
}
