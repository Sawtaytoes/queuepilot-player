package dev.queuepilot.player

import org.json.JSONArray
import org.json.JSONObject

/**
 * The loaded part of a library's paged listing: one window without gaps, [start] to [end], that
 * begins on a row boundary. Pages join it at either end. A letter jump starts a new window. This
 * class holds what is loaded and what to load next; [LibraryGrid] reads and draws it.
 */
internal class LibraryWindow(val columns: Int, start: Int) {
    val pageSize: Int = LibraryBrowse.pageSize(columns)
    var start: Int = start
        private set
    var end: Int = start
        private set

    /** The listing's size, or -1 while the server has not said. */
    var total: Int = -1
    var isCached: Boolean = false
        private set

    /** Nothing follows the window. */
    var isComplete: Boolean = false
        private set
    var isLoadingLater: Boolean = false
        private set
    var isLoadingEarlier: Boolean = false
        private set

    /** Whether the last read of an earlier page failed; the next move asks for it again. */
    var hasMissedEarlier: Boolean = false
        private set

    /** The first item read, to notice a server that ignores paging and sends it again. */
    private var first: JSONObject? = null
    private val entries = HashMap<Int, PlexCatalog.Entry>()

    val isEmpty: Boolean get() = start == end

    fun entry(index: Int): PlexCatalog.Entry? = entries[index]

    /** The item with this spoken name, [preferred] when several share it, or -1. */
    fun find(spoken: String, preferred: Int): Int {
        if (spoken.isEmpty()) return -1
        fun isNamed(index: Int) = entries[index]?.let(::spoken) == spoken
        return if (isNamed(preferred)) {
            preferred
        } else {
            (start until end).firstOrNull(::isNamed) ?: -1
        }
    }

    /** What a page after the window did. */
    enum class Later {
        /** The first page is here. */
        FIRST,

        /** More titles follow the ones on show. */
        MORE,

        /** The listing is empty. */
        EMPTY,

        /** The remembered place is past the listing's end, so the window starts at its top. */
        RESTART,

        /** The server ignored paging and sent the listing again, so it is complete. */
        REPEAT
    }

    /** Claims the read of the page after the window: its first index, or -1 when none is due. */
    fun startLater(): Int {
        if (isLoadingLater || isComplete) return -1
        isLoadingLater = true
        return end
    }

    fun later(page: JSONArray, listed: Int, isSaved: Boolean): Later {
        isLoadingLater = false
        val isFirst = isEmpty
        if (listed >= 0) total = listed
        isCached = isCached || isSaved
        val count = page.length()
        if (count == 0 && isFirst && end > 0) {
            start = 0
            end = 0
            return Later.RESTART
        }
        if (!isFirst && LibraryBrowse.isRepeat(first, page)) {
            isComplete = true
            return Later.REPEAT
        }
        if (isFirst) first = page.optJSONObject(0)
        put(page, end)
        end += count
        // More than a page means the server ignored paging and sent the whole listing.
        isComplete = count != pageSize || (total in 0..end)
        return when {
            !isFirst -> Later.MORE
            count == 0 -> Later.EMPTY
            else -> Later.FIRST
        }
    }

    fun missedLater() {
        isLoadingLater = false
    }

    /** Claims the read of the page before the window: its indexes, or null when none is due. */
    fun startEarlier(): IntRange? {
        if (isLoadingEarlier || start <= 0) return null
        isLoadingEarlier = true
        hasMissedEarlier = false
        return LibraryBrowse.earlierStart(start, pageSize) until start
    }

    /** Whether the page joined the window; it does not when the listing changed meanwhile. */
    fun earlier(page: JSONArray, asked: IntRange): Boolean {
        isLoadingEarlier = false
        if (page.length() != asked.count()) {
            hasMissedEarlier = true
            return false
        }
        put(page, asked.first)
        start = asked.first
        return true
    }

    fun missedEarlier() {
        isLoadingEarlier = false
        hasMissedEarlier = true
    }

    private fun put(page: JSONArray, from: Int) {
        for (i in 0 until page.length()) {
            entries[from + i] = PlexCatalog.Entry.fromJson(page.optJSONObject(i) ?: JSONObject())
        }
    }

    fun needsLater(focused: Int): Boolean =
        LibraryBrowse.needsLater(focused, end, columns, isComplete)

    fun needsEarlier(focused: Int): Boolean = LibraryBrowse.needsEarlier(focused, start, columns)

    /**
     * Whether Up from the window's first row waits for the page above it, so a held Up never
     * skips the titles before a jump. After a failed read it goes on to the tools instead.
     */
    val isTopHeld: Boolean get() = start > 0 && !hasMissedEarlier

    /** The indexes of each row from [from] to [until]. */
    fun rows(from: Int, until: Int): List<IntRange> =
        (from until until step columns).map { it until minOf(it + columns, until) }

    companion object {
        /** A title's spoken name, with its library in All Movies and Shows. */
        fun spoken(entry: PlexCatalog.Entry): String =
            LibraryChip.spoken(entry.spoken(), entry.facts())
    }
}
