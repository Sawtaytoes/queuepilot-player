package dev.queuepilot.player

import java.time.DateTimeException
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs
import org.json.JSONArray

/**
 * One person's bedtime, as QueuePilot gives it: `people[].bedtime`, a wall-clock "HH:MM" on the
 * server's clock (`timeZone`). A bedtime belongs to a person, and only some people have one. The
 * guide draws it; it never blocks, delays, or locks playback.
 */
internal data class GuideSleeper(val id: String, val name: String, val time: LocalTime)

/** Every person's bedtime, and the zone they are read in. Empty from an older server. */
internal data class GuideBedtimes(
    val sleepers: List<GuideSleeper> = emptyList(),
    val zone: ZoneId = ZoneId.systemDefault()
)

/**
 * One flag on the ruler: a bedtime, at [atMs], for [names] (the people being watched for who
 * share it, in roster order). [ids] are those people.
 */
internal data class GuideBedtimeFlag(
    val atMs: Long,
    val ids: List<String>,
    val names: List<String>
) {
    /** "Ada", "Ada and Grace", "Ada, Grace, and Linus". */
    val who: String get() = WatchingText.names(names)

    /** "Bedtime 8:30 PM · Ada and Grace", with [clock] the guide's own clock. */
    fun label(clock: (Long) -> String): String = "Bedtime ${clock(atMs)} · $who"
}

internal object GuideBedtime {
    /** A bedtime passed longer ago than this belongs to last night, not tonight. */
    const val PAST_MS = 6 * 60 * 60_000L

    /** A bedtime further ahead than this is not tonight's yet, so the guide shows nothing. */
    const val AHEAD_MS = 8 * 60 * 60_000L

    /** Reads `people` and `timeZone` from `GET /api/native/queues`. Bad values are skipped. */
    fun read(people: JSONArray?, timeZone: String?): GuideBedtimes {
        val zone =
            try {
                if (timeZone.isNullOrBlank()) ZoneId.systemDefault() else ZoneId.of(timeZone)
            } catch (_: DateTimeException) {
                ZoneId.systemDefault()
            }
        val sleepers =
            (0 until (people?.length() ?: 0)).mapNotNull { i ->
                val person = people?.optJSONObject(i) ?: return@mapNotNull null
                val id = if (person.isNull("id")) "" else person.optString("id")
                val time = if (person.isNull(
                        "bedtime"
                    )
                ) {
                    null
                } else {
                    parse(person.optString("bedtime"))
                }
                if (id.isEmpty() || time == null) return@mapNotNull null
                val name = if (person.isNull("displayName")) "" else person.optString("displayName")
                GuideSleeper(id, name.ifEmpty { id }, time)
            }
        return GuideBedtimes(sleepers, zone)
    }

    /** "20:30" → 20:30; anything that is not a 24-hour "HH:MM" → null. */
    fun parse(text: String): LocalTime? {
        val match = Regex("""^([01]\d|2[0-3]):([0-5]\d)$""").find(text.trim()) ?: return null
        return LocalTime.of(match.groupValues[1].toInt(), match.groupValues[2].toInt())
    }

    /**
     * When [time] falls tonight, as epoch ms: its first occurrence in [zone] after [nowMs] less
     * [PAST_MS]. So at 9 PM a 8:30 PM bedtime is the one half an hour ago, and at 11 PM a
     * 12:30 AM bedtime is the one after midnight. Null when that is more than [AHEAD_MS] away,
     * as in the morning. A time that a daylight-saving change skips moves forward with the clock.
     */
    fun tonight(time: LocalTime, zone: ZoneId, nowMs: Long): Long? {
        val from = nowMs - PAST_MS
        val day = Instant.ofEpochMilli(from).atZone(zone).toLocalDate()
        val at =
            (0L..2L).asSequence()
                .map { ZonedDateTime.of(day.plusDays(it), time, zone).toInstant().toEpochMilli() }
                .firstOrNull { it > from } ?: return null
        return at.takeIf { it - nowMs <= AHEAD_MS }
    }

    /**
     * The flags for the people in [ids] who have a bedtime tonight: one per time, people who share
     * it together, earliest first. A person with no bedtime adds nothing.
     */
    fun flags(
        bedtimes: GuideBedtimes,
        ids: Collection<String>,
        nowMs: Long
    ): List<GuideBedtimeFlag> {
        val wanted = ids.toSet()
        return bedtimes.sleepers
            .filter { it.id in wanted }
            .mapNotNull { sleeper ->
                tonight(sleeper.time, bedtimes.zone, nowMs)?.let { at -> at to sleeper }
            }
            .groupBy({ it.first }, { it.second })
            .toSortedMap()
            .map { (at, people) ->
                GuideBedtimeFlag(at, people.map { it.id }, people.map { it.name })
            }
    }

    /**
     * The people a bedtime is shown for: the people picked, or everybody when Everyone is
     * watching. [everybody] is every person QueuePilot lists.
     */
    fun watched(watching: GuideWatching, everybody: Collection<String>): Collection<String> =
        if (watching.isEveryone) everybody else watching.people.map { it.id }

    /** A row's flags: only its own people who are also being watched for. */
    fun forRow(
        bedtimes: GuideBedtimes,
        watched: Collection<String>,
        rowPeople: Collection<String>,
        nowMs: Long
    ): List<GuideBedtimeFlag> {
        val shown = watched.toSet()
        return flags(bedtimes, rowPeople.filter { it in shown }, nowMs)
    }

    /**
     * The top area's words for a title that ends at [endMs]: "Runs 1 h 31 min past Ada's
     * bedtime", "Done 1 h 9 min before Ada's bedtime", or "Ends at Ada's bedtime". It names the
     * row's earliest bedtime, [flag]. Minutes are rounded, as the guide's other lengths are.
     */
    fun fit(endMs: Long, flag: GuideBedtimeFlag): GuideBedtimeFit {
        val whose = possessive(flag.who) + " bedtime"
        val minutes = Math.round((endMs - flag.atMs) / 60_000.0)
        return when {
            minutes > 0 -> GuideBedtimeFit(
                "Runs ${GuideText.length(minutes * 60_000)} past $whose",
                isLate = true
            )

            minutes < 0 -> GuideBedtimeFit(
                "Done ${GuideText.length(-minutes * 60_000)} before $whose",
                isLate = false
            )

            else -> GuideBedtimeFit("Ends at $whose", isLate = false)
        }
    }

    /** "Ada's", "Ada and Grace's", "Charles'". */
    fun possessive(who: String): String = if (who.endsWith("s")) "$who'" else "$who's"

    /** The flag's moon is centered this far right of its left edge, so the moon marks the time. */
    const val LEAD = 20f

    /**
     * Where a notch for a bedtime at [x] is drawn on a row whose focused place has [ring] (its
     * left to right, in dp from Now; null when the row has no focus), and how far it moves in from
     * the row's edges: [ringWidth] inside the ring, so the ring stays whole, and 0 outside it. A
     * notch that would cover a side of the ring or its rounded corner, [corner] wide, moves just
     * clear of it, on its bedtime's side, so it still shows; when the [view] would cut it there,
     * it goes to the other side of the ring's edge. Null only when neither place is in view.
     */
    fun notch(
        x: Float,
        ring: ClosedFloatingPointRange<Float>?,
        ringWidth: Float,
        corner: Float,
        notchWidth: Float,
        view: ClosedFloatingPointRange<Float>
    ): GuideNotch? {
        if (ring == null) return GuideNotch(x, 0f)
        val half = notchWidth / 2
        val reach = maxOf(ringWidth, corner) + half
        val edge =
            listOf(ring.start, ring.endInclusive).firstOrNull { abs(x - it) < reach }
                ?: return GuideNotch(x, if (x in ring) ringWidth else 0f)
        val step = if (edge == ring.start) reach else -reach
        val inside = GuideNotch(edge + step, ringWidth)
        val outside = GuideNotch(edge - step, 0f)
        return (if (x in ring) listOf(inside, outside) else listOf(outside, inside))
            .firstOrNull { it.x - half >= view.start && it.x + half <= view.endInclusive }
    }

    /** The room kept between two flags. */
    const val GAP = 12f

    /**
     * Where each flag goes in the ruler's flag lane, in dp from Now, when the timeline is at
     * [offset] and [viewport] wide. [widths] are the flags' drawn widths. The lane is above the
     * times, so a flag never covers a time or the Now mark. A flag puts its moon on its bedtime,
     * slides left or right as far as it must to stay whole in the view, and keeps [GAP] from the
     * flags beside it: near the right edge, an earlier flag slides left to make room for a later
     * one. A bedtime out of view has no flag, and neither has a flag that cannot be whole, which
     * leaves the room to the flags before it.
     */
    fun place(
        flags: List<GuideBedtimeFlag>,
        widths: List<Float>,
        nowMs: Long,
        offset: Float,
        viewport: Float
    ): List<GuidePlacedFlag> {
        val first = offset + GuideLayout.RULER_EDGE
        val last = offset + viewport - GuideLayout.RULER_EDGE
        val shown =
            flags.zip(widths).filter { (flag, _) ->
                GuideLayout.widthOf(flag.atMs - nowMs) in offset..(offset + viewport)
            }.toMutableList()
        while (shown.isNotEmpty()) {
            val lefts = FloatArray(shown.size)
            // Left to right: on its bedtime, kept whole at the right edge, after the one before.
            var after = first
            shown.forEachIndexed { i, (flag, width) ->
                val x = GuideLayout.widthOf(flag.atMs - nowMs)
                lefts[i] = maxOf(minOf(x - LEAD, last - width), after)
                after = lefts[i] + width + GAP
            }
            // Right to left: one pushed past the right edge pushes those before it left.
            var before = last
            for (i in shown.indices.reversed()) {
                lefts[i] = minOf(lefts[i], before - shown[i].second)
                before = lefts[i] - GAP
            }
            if (lefts[0] >= first) {
                return shown.mapIndexed { i, (flag, width) ->
                    GuidePlacedFlag(flag, lefts[i], width)
                }
            }
            // Too many to be whole together: the latest gives up its room.
            shown.removeAt(shown.lastIndex)
        }
        return emptyList()
    }
}

/** A notch where a row draws it: at [x], in dp from Now, [inset] in from the row's edges. */
internal data class GuideNotch(val x: Float, val inset: Float)

/** A flag where the ruler draws it: [left] and [width] in dp from Now. */
internal data class GuidePlacedFlag(val flag: GuideBedtimeFlag, val left: Float, val width: Float)

/** The top area's bedtime words, and whether the title runs past the bedtime. */
internal data class GuideBedtimeFit(val text: String, val isLate: Boolean)
