package dev.queuepilot.player

import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A bedtime belongs to a person: one flag per time for the people being watched for, notches only
 * on their rows, and plain words for how a title fits. The people and times are invented.
 */
class GuideBedtimeTest {
    private val zone = ZoneId.of("America/Chicago")
    private val minute = 60_000L

    private fun at(text: String): Long = ZonedDateTime.parse(text).toInstant().toEpochMilli()

    private fun person(id: String, name: String?, bedtime: Any?) = JSONObject()
        .put("id", id)
        .put("displayName", name ?: JSONObject.NULL)
        .put("bedtime", bedtime ?: JSONObject.NULL)

    private val roster = GuideBedtimes(
        listOf(
            GuideSleeper("ada", "Ada", LocalTime.of(20, 30)),
            GuideSleeper("grace", "Grace", LocalTime.of(21, 15)),
            GuideSleeper("lin", "Lin", LocalTime.of(20, 30))
        ),
        zone
    )

    /** 7:00 PM on a winter evening in the roster's zone. */
    private val evening = at("2026-01-15T19:00-06:00[America/Chicago]")

    private fun clock(ms: Long): String = GuideText.clock(ms, zone, is24Hour = false)

    @Test
    fun readsEachBedtimeInTheServersZoneAndSkipsTheRest() {
        val people = JSONArray()
            .put(person("ada", "Ada", "20:30"))
            .put(person("grace", "Grace", null))
            .put(person("lin", null, "21:05"))
            .put(person("kai", "Kai", "9 PM"))
            .put(person("", "Nobody", "20:00"))
            .put(JSONObject().put("id", "old").put("displayName", "Old"))
        val read = GuideBedtime.read(people, "America/Chicago")
        assertEquals(zone, read.zone)
        assertEquals(
            listOf(
                GuideSleeper("ada", "Ada", LocalTime.of(20, 30)),
                GuideSleeper("lin", "lin", LocalTime.of(21, 5))
            ),
            read.sleepers
        )
    }

    @Test
    fun anOlderServerOrABadZoneFallsBackToTheTvsZone() {
        assertEquals(ZoneId.systemDefault(), GuideBedtime.read(JSONArray(), null).zone)
        assertEquals(ZoneId.systemDefault(), GuideBedtime.read(JSONArray(), "").zone)
        assertEquals(ZoneId.systemDefault(), GuideBedtime.read(JSONArray(), "Not/AZone").zone)
        assertTrue(GuideBedtime.read(null, null).sleepers.isEmpty())
    }

    @Test
    fun onlyATwentyFourHourTimeOfDayParses() {
        assertEquals(LocalTime.of(20, 30), GuideBedtime.parse("20:30"))
        assertEquals(LocalTime.of(0, 5), GuideBedtime.parse("00:05"))
        assertEquals(LocalTime.of(23, 59), GuideBedtime.parse("23:59"))
        for (bad in listOf("24:00", "20:60", "8:30", "8:30 PM", "", "2030")) {
            assertNull(bad, GuideBedtime.parse(bad))
        }
    }

    @Test
    fun tonightIsTheNextBedtimeOrOneThatPassedThisEvening() {
        val time = LocalTime.of(20, 30)
        val tonight = at("2026-01-15T20:30-06:00[America/Chicago]")
        assertEquals(tonight, GuideBedtime.tonight(time, zone, evening))
        // Half an hour after it, it is still tonight's, now in the past.
        assertEquals(tonight, GuideBedtime.tonight(time, zone, tonight + 30 * minute))
        // At 1 AM it is last evening's, four and a half hours ago.
        val late = at("2026-01-16T01:00-06:00[America/Chicago]")
        assertEquals(tonight, GuideBedtime.tonight(time, zone, late))
        // In the morning it is neither: last night's is long past, and tonight's is far ahead.
        assertNull(GuideBedtime.tonight(time, zone, at("2026-01-16T08:00-06:00[America/Chicago]")))
        assertNull(GuideBedtime.tonight(time, zone, at("2026-01-16T03:00-06:00[America/Chicago]")))
    }

    @Test
    fun aBedtimeAfterMidnightIsTonightsToo() {
        val time = LocalTime.of(0, 30)
        val now = at("2026-01-15T23:00-06:00[America/Chicago]")
        assertEquals(
            at("2026-01-16T00:30-06:00[America/Chicago]"),
            GuideBedtime.tonight(time, zone, now)
        )
    }

    @Test
    fun aBedtimeStaysOnTheWallClockAcrossADaylightSavingChange() {
        // Summer: 8:30 PM is still 8:30 PM on the clock, an hour less from UTC.
        val summer = at("2026-07-15T19:00-05:00[America/Chicago]")
        assertEquals(
            at("2026-07-15T20:30-05:00[America/Chicago]"),
            GuideBedtime.tonight(LocalTime.of(20, 30), zone, summer)
        )
        // A time the change skips moves forward with the clock: 2:30 AM is 3:30 AM that night.
        val spring = at("2026-03-08T00:00-06:00[America/Chicago]")
        assertEquals(
            at("2026-03-08T03:30-05:00[America/Chicago]"),
            GuideBedtime.tonight(LocalTime.of(2, 30), zone, spring)
        )
    }

    @Test
    fun peopleWhoShareABedtimeShareOneFlagInRosterOrder() {
        val flags = GuideBedtime.flags(roster, listOf("lin", "grace", "ada"), evening)
        assertEquals(2, flags.size)
        assertEquals(listOf("ada", "lin"), flags[0].ids)
        assertEquals("Ada and Lin", flags[0].who)
        assertEquals("Bedtime 8:30 PM · Ada and Lin", flags[0].label(::clock))
        assertEquals("Bedtime 9:15 PM · Grace", flags[1].label(::clock))
        assertTrue(flags[0].atMs < flags[1].atMs)
    }

    @Test
    fun aPersonWithNoBedtimeOrNotWatchedAddsNothing() {
        assertEquals(
            emptyList<GuideBedtimeFlag>(),
            GuideBedtime.flags(roster, listOf("kai"), evening)
        )
        assertEquals(
            emptyList<GuideBedtimeFlag>(),
            GuideBedtime.flags(roster, emptyList(), evening)
        )
        val grace = GuideBedtime.flags(roster, listOf("grace", "kai"), evening)
        assertEquals(listOf(listOf("grace")), grace.map { it.ids })
    }

    @Test
    fun everyoneWatchingShowsEveryBedtimeAndAPickShowsOnlyItsPeople() {
        val everybody = listOf("ada", "grace", "lin")
        assertEquals(everybody, GuideBedtime.watched(GuideWatching(emptyList()), everybody))
        val picked = GuideWatching(listOf(WatchingPerson("grace", "Grace")))
        assertEquals(listOf("grace"), GuideBedtime.watched(picked, everybody))
    }

    @Test
    fun aRowShowsOnlyItsOwnPeopleWhoAreBeingWatchedFor() {
        val watched = listOf("ada", "grace")
        val friends = GuideBedtime.forRow(roster, watched, listOf("ada", "lin"), evening)
        // Lin shares Ada's bedtime but is not being watched for, so the flag is Ada's alone.
        assertEquals(listOf(listOf("ada")), friends.map { it.ids })
        assertTrue(GuideBedtime.forRow(roster, watched, listOf("lin", "kai"), evening).isEmpty())
        assertTrue(GuideBedtime.forRow(roster, watched, emptyList(), evening).isEmpty())
    }

    @Test
    fun theTopAreaSaysHowATitleFitsTheRowsBedtime() {
        val flag = GuideBedtimeFlag(evening, listOf("ada"), listOf("Ada"))
        val late = GuideBedtime.fit(evening + 91 * minute, flag)
        assertEquals("Runs 1 h 31 min past Ada's bedtime", late.text)
        assertTrue(late.isLate)
        val early = GuideBedtime.fit(evening - 69 * minute, flag)
        assertEquals("Done 1 h 9 min before Ada's bedtime", early.text)
        assertFalse(early.isLate)
        assertEquals(
            "Done 5 min before Ada's bedtime",
            GuideBedtime.fit(evening - 5 * minute, flag).text
        )
        // Less than half a minute either way is "at" the bedtime, never "0 min".
        assertEquals("Ends at Ada's bedtime", GuideBedtime.fit(evening + 20_000, flag).text)
        assertEquals("Ends at Ada's bedtime", GuideBedtime.fit(evening - 20_000, flag).text)
    }

    @Test
    fun theWordsNameEveryoneWhoSharesTheBedtime() {
        val pair = GuideBedtimeFlag(evening, listOf("ada", "lin"), listOf("Ada", "Lin"))
        assertEquals(
            "Runs 30 min past Ada and Lin's bedtime",
            GuideBedtime.fit(evening + 30 * minute, pair).text
        )
        assertEquals("Charles'", GuideBedtime.possessive("Charles"))
    }

    private fun flag(minutes: Long, vararg names: String) =
        GuideBedtimeFlag(evening + minutes * minute, names.map { it.lowercase() }, names.toList())

    private fun place(flags: List<GuideBedtimeFlag>, offset: Float = 0f) =
        GuideBedtime.place(flags, flags.map { 200f }, evening, offset, 900f)

    @Test
    fun aFlagPutsItsMoonOnItsBedtimeAndSlidesToStayWhole() {
        val x = GuideLayout.widthOf(60 * minute)
        assertEquals(x - GuideBedtime.LEAD, place(listOf(flag(60, "Ada"))).single().left, 0.01f)
        // Near the right edge it slides left until it is whole.
        val far = place(listOf(flag(160, "Ada"))).single()
        assertEquals(900f - GuideLayout.RULER_EDGE - 200f, far.left, 0.01f)
        // Just after Now it slides right of the left edge; its lane is above the Now mark.
        val soon = place(listOf(flag(2, "Ada"))).single()
        assertEquals(GuideLayout.RULER_EDGE, soon.left, 0.01f)
        // Scrolled sideways, the left edge moves with the view.
        val scrolled = place(listOf(flag(80, "Ada")), offset = 420f).single()
        assertEquals(420f + GuideLayout.RULER_EDGE, scrolled.left, 0.01f)
    }

    @Test
    fun flagsNeverOverlapAndABedtimeOutOfViewHasNone() {
        val placed = place(listOf(flag(30, "Ada"), flag(45, "Grace")))
        assertEquals(placed[0].left + 200f + GuideBedtime.GAP, placed[1].left, 0.01f)
        // Scrolled past it, or a bedtime already passed: no flag.
        assertTrue(place(listOf(flag(30, "Ada")), offset = 400f).isEmpty())
        assertTrue(place(listOf(flag(-10, "Ada"))).isEmpty())
        // Two near the right edge: the first slides left, so the second is whole too.
        val crowded = place(listOf(flag(150, "Ada"), flag(160, "Grace")))
        assertEquals(listOf(listOf("ada"), listOf("grace")), crowded.map { it.flag.ids })
        assertEquals(900f - GuideLayout.RULER_EDGE - 200f, crowded[1].left, 0.01f)
        assertEquals(crowded[1].left - GuideBedtime.GAP - 200f, crowded[0].left, 0.01f)
        // Five that cannot all be whole: the latest give up their room, the earliest stay.
        val five = place((0 until 5).map { flag(100L + it, "P$it") })
        assertEquals(listOf("p0", "p1", "p2", "p3"), five.map { it.flag.ids.single() })
        for ((a, b) in five.zipWithNext()) {
            assertTrue(b.left >= a.left + 200f + GuideBedtime.GAP - 0.01f)
        }
        assertTrue(five.first().left >= GuideLayout.RULER_EDGE)
        assertTrue(five.last().left + 200f <= 900f - GuideLayout.RULER_EDGE + 0.01f)
    }

    @Test
    fun aRulerLabelIsDrawnOnlyWhole() {
        assertTrue(GuideLayout.isWhole(100f, 80f, 0f, 900f))
        // Cut at the left edge after a sideways scroll, as "0:30 PM" was.
        assertFalse(GuideLayout.isWhole(410f, 80f, 420f, 900f))
        // Cut at the right edge.
        assertFalse(GuideLayout.isWhole(850f, 80f, 0f, 900f))
        // Touching an edge is not whole: each keeps RULER_EDGE of room.
        assertFalse(GuideLayout.isWhole(0f, 80f, 0f, 900f))
        assertTrue(GuideLayout.isWhole(GuideLayout.RULER_EDGE, 80f, 0f, 900f))
    }

    @Test
    fun aBedtimeIsReadOnTheServersClockNotTheTvs() {
        // The same "20:30" is a different instant in Tokyo than in Chicago.
        val tokyo = GuideBedtime.read(JSONArray().put(person("ada", "Ada", "20:30")), "Asia/Tokyo")
        val now = at("2026-01-15T19:00+09:00[Asia/Tokyo]")
        assertEquals(
            at("2026-01-15T20:30+09:00[Asia/Tokyo]"),
            GuideBedtime.flags(tokyo, listOf("ada"), now).single().atMs
        )
    }

    @Test
    fun aBedtimeInTheRepeatedHourIsItsFirstTime() {
        // November 1, 2026: 1:30 AM happens twice in Chicago; the bedtime is the first, CDT.
        val now = at("2026-10-31T23:00-05:00[America/Chicago]")
        assertEquals(
            at("2026-11-01T01:30-05:00[America/Chicago]"),
            GuideBedtime.tonight(LocalTime.of(1, 30), zone, now)
        )
    }

    @Test
    fun aBedtimeExactlyEightHoursAheadIsShownAndOneMinuteMoreIsNot() {
        val time = LocalTime.of(20, 30)
        val tonight = at("2026-01-15T20:30-06:00[America/Chicago]")
        assertEquals(tonight, GuideBedtime.tonight(time, zone, tonight - GuideBedtime.AHEAD_MS))
        assertNull(GuideBedtime.tonight(time, zone, tonight - GuideBedtime.AHEAD_MS - minute))
    }

    @Test
    fun aNotchKeepsTheFocusRingWhole() {
        val ring = 100f..260f
        val view = 0f..900f
        val notch = { x: Float, r: ClosedFloatingPointRange<Float>? ->
            GuideBedtime.notch(x, r, 3f, 6f, 3f, view)
        }
        // No focus on the row: the notch sits on the row's edges.
        assertEquals(GuideNotch(180f, 0f), notch(180f, null))
        // Inside the focused place: it starts inside the ring.
        assertEquals(GuideNotch(180f, 3f), notch(180f, ring))
        assertEquals(GuideNotch(108f, 3f), notch(108f, ring))
        // Outside it: on the edges.
        assertEquals(GuideNotch(300f, 0f), notch(300f, ring))
        assertEquals(GuideNotch(92f, 0f), notch(92f, ring))
    }

    @Test
    fun aNotchAtASideOfTheRingMovesJustClearOfIt() {
        val ring = 100f..260f
        val notch = { x: Float -> GuideBedtime.notch(x, ring, 3f, 6f, 3f, 0f..900f) }
        // The ring's width or its corner, whichever is wider, plus half the notch: 7.5 dp.
        for (x in listOf(100f, 103f, 104.5f, 107f)) {
            assertEquals("x = $x", GuideNotch(107.5f, 3f), notch(x))
        }
        for (x in listOf(98f, 93f)) assertEquals("x = $x", GuideNotch(92.5f, 0f), notch(x))
        for (x in listOf(260f, 257f, 253f)) {
            assertEquals("x = $x", GuideNotch(252.5f, 3f), notch(x))
        }
        assertEquals(GuideNotch(267.5f, 0f), notch(262f))
    }

    @Test
    fun aMessageRowKeepsANotchAtEitherEdgeOfTheTimeline() {
        // A message cell's ring fills the timeline, less the gap at its right end.
        val view = 420f..1320f
        val ring = 420f..1316f
        val notch = { x: Float -> GuideBedtime.notch(x, ring, 3f, 6f, 3f, view) }
        assertEquals(GuideNotch(427.5f, 3f), notch(421f))
        // Just past the ring at the right edge: outside would be cut, so it goes inside.
        assertEquals(GuideNotch(1308.5f, 3f), notch(1318f))
        assertEquals(GuideNotch(1308.5f, 3f), notch(1312f))
    }

    // Android's org.json reads a JSON null id as "null"; the reference org.json these tests use
    // reads it as "", so this pins the result, and GuideBedtime.read's isNull check pins Android.
    @Test
    fun aPersonWithANullIdIsSkipped() {
        val people = JSONArray().put(
            JSONObject().put("id", JSONObject.NULL).put("bedtime", "20:30")
        )
        assertTrue(GuideBedtime.read(people, "America/Chicago").sleepers.isEmpty())
    }
}
