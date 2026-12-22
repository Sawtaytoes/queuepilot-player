package dev.queuepilot.player

import android.graphics.Color
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import org.json.JSONArray
import org.json.JSONObject

/**
 * A library's paged poster grid: it reads the pages of its [LibraryWindow] ahead of the focus in
 * both directions, shows them on a [LazyPage], and draws the jump-by-letter bar.
 */
@androidx.media3.common.util.UnstableApi
internal class LibraryGrid(private val host: MainActivity) {
    /**
     * The grid on show. A letter jump gives it a new [window] that starts at the letter; an
     * answer for an earlier window is dropped.
     */
    class Grid(
        val page: LazyPage,
        val path: String,
        val sectionKey: String,
        /** The library's sort, or null for a listing in the server's own order. */
        val sort: LibraryBrowse.Sort?,
        val isFolders: Boolean,
        columns: Int,
        start: Int
    ) {
        var window = LibraryWindow(columns, start)
        val sortParam: String = sort?.param().orEmpty()
        var letters: List<LibraryBrowse.Letter> = emptyList()
        val letterViews = HashMap<String, TextView>()
        var shownLetter = ""

        /** The view with focus while the grid's first title has it ([LazyPage.restingFocus]). */
        fun restingFocus(): View? = page.restingFocus()
    }

    var grid: Grid? = null
        private set

    /** Shows [g] and reads its first page. */
    fun open(g: Grid) {
        grid = g
        g.page.isTopHeld = { g.window.isTopHeld }
        g.page.onCardFocused = { index -> focused(g, index) }
        loadLater(g, -1)
        if (g.sort == LibraryBrowse.DEFAULT_SORT) loadLetters(g)
    }

    /** Forgets the grid with all its titles: its screen is gone. */
    fun close() {
        grid = null
    }

    /** One page of a paged listing, with the listing's total; the last copy when offline. */
    private fun interface Page {
        fun ready(entries: JSONArray, total: Int, isSaved: Boolean)
    }

    private fun fetchPage(path: String, callback: Page, failure: () -> Unit) {
        val request = host.generation
        val session = host.libraryScreen.allSession
        val origin = host.server()
        val secret = host.token()
        val id = host.activeId
        val included = host.libraryScreen.includedLibraries()
        host.network.execute {
            var isSaved = false
            val page =
                try {
                    read(path, origin, secret, id) {
                        // Merged from every included library; there is no saved copy offline.
                        host.allLibraries.page(origin, secret, id, path, session, included) {
                            request == host.generation
                        }
                    }
                } catch (_: Exception) {
                    isSaved = true
                    savedPage(path, origin, id)
                }
            host.runOnUiThread {
                when {
                    request != host.generation -> Unit

                    page == null -> failure()

                    id == host.activeId ->
                        callback.ready(
                            page.optJSONArray("entries") ?: JSONArray(),
                            page.optInt("total", -1),
                            isSaved
                        )
                }
            }
        }
    }

    private fun read(
        path: String,
        origin: String,
        secret: String,
        id: String,
        readAll: () -> JSONObject
    ): JSONObject {
        if (AllLibraries.isPath(path)) return readAll()
        val xml = PlexCatalog.get(PlexCatalog.url(origin, path), secret, 16 * 1024 * 1024)
        val page =
            JSONObject().put("entries", PlexCatalog.list(xml))
                .put("total", PlexCatalog.totalSize(xml))
        Files.write(
            host.cacheFile(id, origin, path).toPath(),
            page.toString().toByteArray(StandardCharsets.UTF_8)
        )
        return page
    }

    private fun savedPage(path: String, origin: String, id: String): JSONObject? = try {
        val saved = Files.readAllBytes(host.cacheFile(id, origin, path).toPath())
        JSONObject(String(saved, StandardCharsets.UTF_8))
    } catch (_: Exception) {
        null
    }

    private fun showCount(g: Grid) {
        val window = g.window
        val count = if (window.total >= 0) window.total else window.end
        host.status.text =
            when {
                window.isCached -> SAVED
                g.sort != null && window.total >= 0 -> LibraryBrowse.countLine(count, g.sort)
                else -> "$count ${if (count == 1) "title" else "titles"}"
            }
    }

    /**
     * Loads the page after the window. [focusIndex] is the item to focus when this is the
     * window's first page (a letter jump), or -1 for the remembered or first item.
     */
    private fun loadLater(g: Grid, focusIndex: Int) {
        val window = g.window
        val from = window.startLater()
        if (from < 0) return
        val isFirst = window.isEmpty
        fetchPage(
            LibraryBrowse.pagePath(g.path, g.sortParam, from, window.pageSize),
            { entries, total, isSaved ->
                if (g !== grid || window !== g.window) return@fetchPage
                val answer = window.later(entries, total, isSaved)
                if (answer == LibraryWindow.Later.RESTART) {
                    loadLater(g, -1)
                    return@fetchPage
                }
                val added = rows(g, from, window.end)
                when (answer) {
                    LibraryWindow.Later.FIRST -> g.page.show(added)
                    LibraryWindow.Later.MORE -> g.page.showBelow(added)
                    else -> Unit
                }
                showCount(g)
                if (answer == LibraryWindow.Later.EMPTY && !isSaved) {
                    host.status.text = "No titles found in this library."
                }
                if (answer != LibraryWindow.Later.FIRST) return@fetchPage
                if (focusIndex in from until window.end) {
                    // A jump is chosen on the bar, so its title takes focus even after a touch.
                    g.page.focusCard(focusIndex, isFromTouch = true)
                } else {
                    host.handler.post { focusFirst(g, window) }
                }
            },
            {
                if (g !== grid || window !== g.window) return@fetchPage
                window.missedLater()
                if (!isFirst) return@fetchPage
                host.status.text =
                    "Your server is unavailable and this listing isn't saved yet."
                host.content.addView(
                    host.ui.button("Try again", { host.render(host.current) }, true)
                )
            }
        )
    }

    /** The title the viewer left, or the control above the grid, or the window's first title. */
    private fun focusFirst(g: Grid, window: LibraryWindow) {
        if (g !== grid || window !== g.window) return
        // A library's Recently Added row may already hold the screen's first focus.
        if (RecentlyAddedRow.holds(host.currentFocus)) return
        val name = host.focusMemory.getOrDefault(host.current, "")
        val title = window.find(name, host.current.position())
        if (title >= 0) {
            g.page.focusCard(title, isFromTouch = false)
            return
        }
        val control = host.screenHost.rememberedView()?.takeIf(g.page::isInHeader)
        if (control?.requestFocus() != true) {
            g.page.focusCard(window.start, isFromTouch = false)
        }
    }

    /** Loads the page before the window; the posters on screen keep their place. */
    private fun loadEarlier(g: Grid) {
        val window = g.window
        val asked = window.startEarlier() ?: return
        fetchPage(
            LibraryBrowse.pagePath(g.path, g.sortParam, asked.first, asked.count()),
            { entries, _, _ ->
                if (g !== grid || window !== g.window) return@fetchPage
                if (window.earlier(entries, asked)) {
                    g.page.showAbove(rows(g, asked.first, asked.last + 1))
                }
            },
            { if (g === grid) window.missedEarlier() }
        )
    }

    private fun rows(g: Grid, from: Int, until: Int): List<PageRow> {
        val art = ServerCardArt(host)
        val width = host.itemWidth(g.window.columns)
        return g.window.rows(from, until).map { row ->
            val cards = row.mapNotNull { index ->
                g.window.entry(index)?.let { card(g, it, index, width, art) }
            }
            PageRow.Cards("titles:${row.first}", cards, ROW_GAP)
        }
    }

    private fun card(
        g: Grid,
        entry: PlexCatalog.Entry,
        index: Int,
        width: Int,
        art: CardArt
    ): PageCard {
        val open = {
            g.page.focusCard(index, isFromTouch = true)
            host.libraryScreen.open(entry, index)
        }
        val line = MainActivity.episodeLine(entry, DetailFacts.kindLine(entry)).orEmpty()
        return PageCard(index, LibraryWindow.spoken(entry), open) { modifier, isFocused ->
            LibraryCard(entry, line, width, art, isFocused, modifier)
        }
    }

    private fun focused(g: Grid, index: Int) {
        if (g !== grid) return
        if (g.window.needsLater(index)) loadLater(g, -1)
        if (g.window.needsEarlier(index)) loadEarlier(g)
        showLetter(g, LibraryBrowse.letterAt(g.letters, index)?.key().orEmpty())
    }

    /** The jump-by-letter bar, from the section's first-character index, under title order. */
    private fun loadLetters(g: Grid) {
        val request = host.generation
        val origin = host.server()
        val secret = host.token()
        val id = host.activeId
        val included = host.libraryScreen.includedLibraries()
        val session = host.libraryScreen.allSession
        host.network.execute {
            val letters =
                try {
                    if (AllLibraries.isPath(g.path)) {
                        host.allLibraries.letters(origin, secret, id, session, included) {
                            request == host.generation
                        }
                    } else {
                        val path = "/library/sections/${g.sectionKey}/firstCharacter"
                        PlexCatalog.letters(
                            PlexCatalog.get(PlexCatalog.url(origin, path), secret, 1024 * 1024)
                        )
                    }
                } catch (_: Exception) {
                    // The grid still scrolls without the bar.
                    emptyList()
                }
            host.runOnUiThread {
                if (request == host.generation && g === grid && letters.isNotEmpty()) {
                    drawLetterBar(g, letters)
                }
            }
        }
    }

    private fun drawLetterBar(g: Grid, letters: List<LibraryBrowse.Letter>) {
        g.letters = letters
        val bar = host.ui.column()
        bar.gravity = Gravity.CENTER_HORIZONTAL
        bar.tag = "letter-bar"
        val height = host.resources.displayMetrics.heightPixels
        // Every letter fits on the screen at any Display size: the cells shrink to fit.
        val cell = ((height - host.dp(32)) / letters.size).coerceAtMost(host.dp(30))
            .coerceAtLeast(host.dp(12))
        for (letter in letters) {
            val view = TextView(host)
            view.text = letter.title()
            view.setTextSize(TypedValue.COMPLEX_UNIT_PX, cell * .56f)
            view.typeface = host.ui.medium()
            view.setTextColor(TvUi.MUTED)
            view.gravity = Gravity.CENTER
            view.includeFontPadding = false
            host.ui.focusable(view, { jumpTo(g, letter) }, Color.TRANSPARENT, 6)
            view.contentDescription = "Jump to " + letter.title()
            g.letterViews[letter.key()] = view
            bar.addView(view, LinearLayout.LayoutParams(host.dp(LETTER_BAR - 8), cell))
        }
        val place =
            FrameLayout.LayoutParams(
                host.dp(LETTER_BAR - 4),
                -2,
                Gravity.END or Gravity.CENTER_VERTICAL
            )
        place.rightMargin = host.dp(4)
        host.shellRoot.addView(bar, place)
        g.page.focusedCard?.let { focused(g, it) }
    }

    /** Marks the letter of the focused title in the bar. */
    private fun showLetter(g: Grid, key: String) {
        if (key == g.shownLetter) return
        g.letterViews[g.shownLetter]?.setTextColor(TvUi.MUTED)
        g.letterViews[key]?.setTextColor(TvUi.ACCENT)
        g.shownLetter = key
    }

    /** Starts the grid at the first title of [letter] and focuses it. */
    private fun jumpTo(g: Grid, letter: LibraryBrowse.Letter) {
        if (g !== grid) return
        val offset = LibraryBrowse.offsetOf(g.letters, letter.key())
        if (offset < 0) return
        if (g.window.entry(offset) != null) {
            g.page.focusCard(offset, isFromTouch = true)
            return
        }
        val columns = g.window.columns
        val total = g.window.total
        g.window = LibraryWindow(columns, LibraryBrowse.rowStart(offset, columns))
        g.window.total = total
        g.page.show(emptyList())
        showLetter(g, "")
        host.status.text = "Jumping to " + letter.title() + "…"
        loadLater(g, offset)
    }

    companion object {
        /** Width kept clear along the right edge of a section grid for the letter bar. */
        const val LETTER_BAR = 44

        /** Between two rows of posters, in dp. */
        private const val ROW_GAP = 22
        private const val SAVED = "Saved listing · your server is currently unavailable"
    }
}
