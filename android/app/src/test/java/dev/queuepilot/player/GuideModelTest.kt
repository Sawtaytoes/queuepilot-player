package dev.queuepilot.player

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Invented guide rows, in the shape of QueuePilot's `GET /api/native/guide/:setId`. */
class GuideModelTest {
    private fun episode(n: Int, season: Int = 1, show: String = "Orbit Nine") = GuideItem(
        title = "Part $n",
        type = "episode",
        show = show,
        season = season,
        episode = n,
        durationMs = 1_440_000
    )

    private val movie = GuideItem(title = "Glass City", type = "movie", durationMs = 6_720_000)

    private fun row(
        end: GuideEnd,
        items: List<GuideItem>,
        length: Int? = 12,
        unit: String = "items"
    ) = GuideRow("picks", length, unit, items.size, end, items)

    @Test
    fun readsARowAndEveryItemField() {
        val json = JSONObject(
            """
            {"id":"orbit","error":null,"guide":{"kind":"picks","isLineupShuffled":false,
             "isRestartPending":false,
             "sitting":{"playbackLength":4,"unit":"items","count":2,"end":"length"},
             "items":[{"title":"The signal","type":"episode","show":"Orbit Nine","season":1,
               "episode":9,"year":2021,"durationMs":1440000,"offsetMs":840000,"state":"in_progress",
               "artwork":{"thumb":"/s.jpg","parentThumb":null,"grandparentThumb":"/g.jpg",
                 "art":"/a.jpg"},
               "ratingKey":"102","serverId":"srv","plexServer":null,"entryKey":"orbit-s1"},
              {"title":"Glass City","type":"movie","show":null,"season":null,"episode":null,
               "year":null,"durationMs":6720000,"offsetMs":0,"state":"unwatched",
               "artwork":{"thumb":"/p.jpg"},"ratingKey":"302","serverId":"srv",
               "entryKey":"glass"}]}}
            """.trimIndent()
        )
        val answer = GuideJson.answer(json)
        assertEquals("orbit", answer.id)
        assertNull(answer.error)
        val row = answer.row!!
        assertEquals(4, row.playbackLength)
        assertEquals(GuideEnd.LENGTH, row.end)
        assertEquals(2, row.count)
        val first = row.items[0]
        assertEquals("Orbit Nine", first.name)
        assertEquals(9, first.episode)
        assertEquals(2021, first.year)
        assertEquals(600_000, first.remainingMs)
        assertEquals("", first.plexServer)
        assertEquals("/s.jpg", first.art.forBlock(true))
        assertEquals("/a.jpg", first.art.forBackdrop())
        val second = row.items[1]
        assertEquals("Glass City", second.name)
        assertNull(second.year)
        assertNull(second.season)
        assertEquals("/p.jpg", second.art.forBlock(false))
    }

    @Test
    fun aRowWithoutAGuideKeepsItsErrorInPlainWords() {
        val answer =
            GuideJson.answer(
                JSONObject("""{"id":"q","guide":null,"error":"Plex is unavailable"}""")
            )
        assertNull(answer.row)
        assertEquals("Plex is unavailable", answer.error)
        val silent = GuideJson.answer(JSONObject("""{"id":"q","guide":null,"error":null}"""))
        assertEquals("QueuePilot sent no lineup for this queue.", silent.error)
    }

    @Test
    fun anUnknownEndPromisesNothing() {
        assertEquals(GuideEnd.MORE, GuideEnd.of("someday"))
        assertEquals(GuideEnd.INFINITE, GuideEnd.of("infinite"))
    }

    @Test
    fun lengthNamesTheMovieOrCountsTheEpisodes() {
        val one = GuideText.marker(row(GuideEnd.LENGTH, listOf(movie), 1, "entries"), "9:52 PM")
        assertEquals(GuideMarker("Stops after this movie", "Done 9:52 PM"), one)
        val two = GuideText.marker(row(GuideEnd.LENGTH, listOf(episode(1), episode(2))), "9:02 PM")
        assertEquals("Stops after 2 episodes", two.title)
        val mixed = GuideText.marker(row(GuideEnd.LENGTH, listOf(episode(1), movie)), "x")
        assertEquals("Stops after 2 titles", mixed.title)
    }

    @Test
    fun queueEndAndAnEmptyQueue() {
        val ends = GuideText.marker(row(GuideEnd.QUEUE, (1..3).map { episode(it) }), "10:00 PM")
        assertEquals(GuideMarker("Queue ends after 3 episodes", "Done 10:00 PM"), ends)
        val last = GuideText.marker(row(GuideEnd.QUEUE, listOf(movie)), "10:00 PM")
        assertEquals("Queue ends after this movie", last.title)
        val empty = GuideRow("picks", 12, "items", 0, GuideEnd.QUEUE, emptyList())
        assertTrue(empty.isEmpty)
        assertEquals(
            GuideMarker("Nothing left to play in this queue", "Add titles to it in QueuePilot"),
            GuideText.marker(empty, "")
        )
        val round = empty.copy(isRestartPending = true)
        assertEquals("The next start begins a new round", GuideText.marker(round, "").detail)
    }

    @Test
    fun infiniteAndMore() {
        val infinite = GuideText.marker(row(GuideEnd.INFINITE, listOf(episode(1)), null), "")
        assertEquals("Keeps playing until you stop", infinite.title)
        val more = GuideText.marker(row(GuideEnd.MORE, listOf(episode(1), episode(2)), 12), "")
        assertEquals(
            GuideMarker("Plays up to 12 episodes", "More are added as it plays"),
            more
        )
        // An ordered queue counts entries, and an entry may be a whole show.
        val entries = GuideText.marker(row(GuideEnd.MORE, listOf(episode(1)), 3, "entries"), "")
        assertEquals("Plays up to 3 titles", entries.title)
        // An entry can be a collection of movies, so even a row of movies counts titles.
        val films = GuideText.marker(row(GuideEnd.MORE, listOf(movie), 2, "entries"), "")
        assertEquals("Plays up to 2 titles", films.title)
        val items = GuideText.marker(row(GuideEnd.MORE, listOf(movie), 2, "items"), "")
        assertEquals("Plays up to 2 movies", items.title)
    }

    @Test
    fun onlyASittingThatStopsSaysThenStops() {
        assertTrue(GuideText.stopsAfterLast(row(GuideEnd.LENGTH, listOf(movie))))
        assertTrue(GuideText.stopsAfterLast(row(GuideEnd.QUEUE, listOf(movie))))
        assertFalse(GuideText.stopsAfterLast(row(GuideEnd.MORE, listOf(movie))))
        assertFalse(GuideText.stopsAfterLast(row(GuideEnd.INFINITE, listOf(movie))))
    }

    @Test
    fun theTopLineCarriesTheReleaseYearForEpisodesToo() {
        assertEquals("S1 · E6 · Part 6 · 1994", GuideText.itemLine(episode(6).copy(year = 1994)))
        assertEquals("1968", GuideText.itemLine(movie.copy(year = 1968)))
        assertEquals("", GuideText.itemLine(movie))
        assertEquals("Special · Part 1", GuideText.itemLine(episode(1, season = 0)))
    }

    @Test
    fun episodeCodesNameTheSeasonOnlyWhenTheRowHasTwo() {
        val oneSeason = listOf(episode(5), episode(6))
        assertEquals("E5", GuideText.code(oneSeason[0], oneSeason))
        val twoSeasons = listOf(episode(12), episode(1, season = 2))
        assertEquals("S2 · E1", GuideText.code(twoSeasons[1], twoSeasons))
        assertEquals("Special", GuideText.code(episode(1, season = 0), oneSeason))
        assertEquals("", GuideText.code(movie, listOf(movie)))
        // A special between seasons does not make a row of one season name its season.
        val withSpecial = listOf(episode(9), episode(1, season = 0), episode(10))
        assertEquals("E10", GuideText.code(withSpecial[2], withSpecial))
    }

    @Test
    fun aShowNameWithSpacesIsStillOneShow() {
        // QueuePilot passes the media server's title through, spaces and all.
        val row = listOf(episode(12), episode(1, season = 2, show = "  Orbit Nine "))
        assertEquals("S1 · E12", GuideText.code(row[0], row))
        assertEquals("S2 · E1", GuideText.code(row[1], row))
        assertEquals("Orbit Nine", row[1].name)
    }

    @Test
    fun twoShowsWithOneNameAreTwoShows() {
        // Two remakes named alike, each with one season in the row: neither names its season.
        val first = episode(3, season = 1).copy(showKey = "srv/100")
        val remake = episode(4, season = 2).copy(showKey = "srv/200")
        val row = listOf(first, remake)
        assertEquals("E3", GuideText.code(first, row))
        assertEquals("E4", GuideText.code(remake, row))
        assertFalse(first.isSameShow(remake))
        // The same show, or one without an identity, is one show.
        assertTrue(first.isSameShow(episode(5).copy(showKey = "srv/100")))
        assertTrue(first.isSameShow(episode(5)))
        assertEquals("S2 · E4", GuideText.code(remake, listOf(episode(3), remake)))
    }

    @Test
    fun aShowIsKnownByItsKeyOrItsPicture() {
        fun item(json: String) = GuideJson.item(JSONObject(json))
        val fromKey =
            item("""{"type":"episode","show":"A","serverId":"s1","grandparentRatingKey":"77"}""")
        assertEquals("s1/77", fromKey.showKey)
        val fromPicture = item(
            """{"type":"episode","show":"A","serverId":"s1",
               "artwork":{"grandparentThumb":"/library/metadata/88/thumb/1700000000"}}"""
        )
        assertEquals("s1/88", fromPicture.showKey)
        assertEquals("", item("""{"type":"episode","show":"A","artwork":{}}""").showKey)
        val otherPicture = item(
            """{"type":"episode","show":"A","artwork":{"grandparentThumb":"/art/poster.jpg"}}"""
        )
        assertEquals("", otherPicture.showKey)
    }

    @Test
    fun aNegativeLengthReadsAsZero() {
        val item =
            GuideJson.item(
                JSONObject("""{"title":"x","type":"movie","durationMs":-5,"offsetMs":-9}""")
            )
        assertEquals(0, item.durationMs)
        assertEquals(0, item.remainingMs)
        assertEquals(
            0,
            GuideItem(title = "y", type = "movie", durationMs = -5, offsetMs = 3).remainingMs
        )
    }

    @Test
    fun lengthsAndPlaces() {
        assertEquals("1 h 38 min", GuideText.length(5_880_000))
        assertEquals("24 min", GuideText.length(1_440_000))
        assertEquals("2 h", GuideText.length(7_200_000))
        assertEquals("1 min", GuideText.length(0))
        assertEquals("starts now", GuideText.place(0))
        assertEquals("2nd in line", GuideText.place(1))
        assertEquals("11th in line", GuideText.place(10))
        assertEquals("22nd in line", GuideText.place(21))
    }

    @Test
    fun theClockFollowsTheTvSetting() {
        val zone = java.time.ZoneId.of("America/Chicago")
        // 2026-12-09 20:14 in Chicago.
        val ms = java.time.ZonedDateTime.of(
            2026,
            12,
            9,
            20,
            14,
            0,
            0,
            zone
        ).toInstant().toEpochMilli()
        assertEquals("8:14 PM", GuideText.clock(ms, zone, false))
        assertEquals("20:14", GuideText.clock(ms, zone, true))
        assertEquals("Wednesday, Dec 9", GuideText.day(ms, zone))
    }
}
