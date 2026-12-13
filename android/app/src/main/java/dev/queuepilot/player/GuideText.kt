package dev.queuepilot.player

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The marker after a row's last block, or the message of a row with nothing in it. */
internal data class GuideMarker(val title: String, val detail: String)

/** The guide's words, kept here so the unit tests read the same text as the screen. */
internal object GuideText {
    private val TWELVE_HOUR = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
    private val DAY = DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.US)

    /** "8:14 PM", or "20:14" on a TV set to the 24-hour clock. */
    fun clock(ms: Long, zone: ZoneId, is24Hour: Boolean): String {
        val time = Instant.ofEpochMilli(ms).atZone(zone)
        return if (is24Hour) {
            String.format(Locale.US, "%02d:%02d", time.hour, time.minute)
        } else {
            TWELVE_HOUR.format(time)
        }
    }

    /** "Tuesday, Dec 9", under the clock. */
    fun day(ms: Long, zone: ZoneId): String = DAY.format(Instant.ofEpochMilli(ms).atZone(zone))

    /** "1 h 38 min", "24 min", "2 h"; never "0 min". */
    fun length(ms: Long): String {
        val minutes = ((ms + 30_000) / 60_000).coerceAtLeast(1)
        val hours = minutes / 60
        val rest = minutes % 60
        return when {
            hours == 0L -> "$rest min"
            rest == 0L -> "$hours h"
            else -> "$hours h $rest min"
        }
    }

    /** "starts now" for the row's first block, then "2nd in line", "3rd in line", … */
    fun place(index: Int): String =
        if (index == 0) "starts now" else ordinal(index + 1) + " in line"

    fun ordinal(n: Int): String {
        val suffix = when {
            n % 100 in 11..13 -> "th"
            n % 10 == 1 -> "st"
            n % 10 == 2 -> "nd"
            n % 10 == 3 -> "rd"
            else -> "th"
        }
        return "$n$suffix"
    }

    /**
     * The episode number on a block: "E5", or "S2 · E5" when the row holds more than one season
     * of that show; Plex's season 0 is "Special", and specials do not count as a season. A movie
     * has none. Episodes are of one show by [GuideItem.isSameShow], so a name with a space at
     * either end is still the same show, and two shows that share a name are two.
     */
    fun code(item: GuideItem, row: List<GuideItem>): String {
        if (!item.isEpisode) return ""
        if (item.season == 0) return "Special"
        val episode = item.episode?.takeIf { it > 0 }?.let { "E$it" } ?: ""
        val seasons =
            row.filter { it.isSameShow(item) }
                .mapNotNull { it.season?.takeIf { season -> season > 0 } }
                .toSet()
        val season = item.season?.takeIf { it > 0 && seasons.size > 1 }?.let { "S$it" } ?: ""
        return listOf(season, episode).filter { it.isNotEmpty() }.joinToString(" · ")
    }

    /**
     * The line under the title at the top: "S1 · E6 · The long night · 1994" for an episode,
     * "1994" for a movie. A missing number or year is left out, never guessed.
     */
    fun itemLine(item: GuideItem): String {
        val year = item.year?.toString() ?: ""
        if (!item.isEpisode) return year
        val episode =
            EpisodeLabel.secondary(
                "episode",
                item.season ?: EpisodeLabel.UNKNOWN,
                item.episode ?: 0,
                item.title
            )
        return listOf(episode, year).filter { it.isNotEmpty() }.joinToString(" · ")
    }

    /** One spoken name for a block: "Orbit Nine, S1 · E9 · The signal". */
    fun spoken(item: GuideItem): String = EpisodeLabel.spoken(
        item.type,
        item.title,
        item.show,
        item.season ?: EpisodeLabel.UNKNOWN,
        item.episode ?: 0
    )

    private enum class Noun(val one: String, val many: String) {
        EPISODE("episode", "episodes"),
        MOVIE("movie", "movies"),
        TITLE("title", "titles")
    }

    /** Episodes, movies, or titles when a row mixes them. */
    private fun nounOf(items: List<GuideItem>): Noun = when {
        items.isNotEmpty() && items.all { it.isEpisode } -> Noun.EPISODE
        items.isNotEmpty() && items.all { it.type == "movie" } -> Noun.MOVIE
        else -> Noun.TITLE
    }

    private fun count(n: Int, noun: Noun): String = "$n ${if (n == 1) noun.one else noun.many}"

    /**
     * The words at the end of a row, or the message of an empty row. [endsAt] is the clock time
     * the last listed item ends ("9:52 PM"), for a sitting that stops there.
     */
    fun marker(row: GuideRow, endsAt: String): GuideMarker {
        if (row.isEmpty) {
            return GuideMarker(
                "Nothing left to play in this queue",
                if (row.isRestartPending) {
                    "The next start begins a new round"
                } else {
                    "Add titles to it in QueuePilot"
                }
            )
        }
        val noun = nounOf(row.items)
        val n = row.count.coerceAtLeast(row.items.size)
        return when (row.end) {
            GuideEnd.LENGTH -> GuideMarker(
                if (n == 1) "Stops after this ${noun.one}" else "Stops after ${count(n, noun)}",
                "Done $endsAt"
            )

            GuideEnd.QUEUE -> GuideMarker(
                if (n == 1) {
                    "Queue ends after this ${noun.one}"
                } else {
                    "Queue ends after ${count(n, noun)}"
                },
                "Done $endsAt"
            )

            GuideEnd.INFINITE -> GuideMarker("Keeps playing until you stop", "No stop is set")

            GuideEnd.MORE -> {
                val length = row.playbackLength
                // An ordered queue counts whole entries, and an entry can be a show or a collection
                // of movies, so an entry is a title whatever the row holds now.
                val unitNoun = if (row.unit == "entries") Noun.TITLE else noun
                if (length == null) {
                    GuideMarker("Keeps adding as it plays", "No length is set")
                } else {
                    GuideMarker(
                        "Plays up to ${count(length, unitNoun)}",
                        "More are added as it plays"
                    )
                }
            }
        }
    }

    /** The last block of a sitting that stops there says "Then stops" at the top. */
    fun stopsAfterLast(row: GuideRow): Boolean =
        row.end == GuideEnd.LENGTH || row.end == GuideEnd.QUEUE
}
