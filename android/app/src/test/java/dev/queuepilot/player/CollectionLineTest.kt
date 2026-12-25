package dev.queuepilot.player

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class CollectionLineTest {
    private fun item(key: String, type: String = "movie", state: String = "unwatched") =
        JSONObject().put("ratingKey", key).put("type", type).put("state", state)

    private fun entry(title: Any, vararg items: JSONObject) = JSONObject()
        .put("type", "collection")
        .put("title", title)
        .put("items", JSONArray(items.toList()))

    private fun line(entry: JSONObject, index: Int, isTruncated: Boolean = false): String {
        val item = entry.getJSONArray("items").getJSONObject(index)
        return CollectionLine.of(entry, item, isTruncated)
    }

    @Test
    fun aFilmNamesItsCollectionAndItsPlaceWithWatchedFilmsCounted() {
        val entry = entry(
            "Collection: Beacon Films Collection",
            item("a", state = "watched"),
            item("b"),
            item("c")
        )
        assertEquals("Beacon Films Collection · 1 of 3", line(entry, 0))
        assertEquals("Beacon Films Collection · 2 of 3", line(entry, 1))
        assertEquals("Beacon Films Collection · 3 of 3", line(entry, 2))
    }

    @Test
    fun aCollectionWithEpisodesOrOneFilmIsNamedWithoutAPlace() {
        val mixed = entry("Collection: Orbit Nine", item("a", "episode"), item("b"))
        assertEquals("Orbit Nine", line(mixed, 0))
        assertEquals("Orbit Nine", line(mixed, 1))
        assertEquals("Solo", line(entry("Collection: Solo", item("a")), 0))
    }

    @Test
    fun aListTheServerCutShortHasNoPlace() {
        val entry = entry("Collection: Beacon Films", item("a"), item("b"))
        assertEquals("Beacon Films", line(entry, 1, isTruncated = true))
    }

    @Test
    fun anItemTheEntryDoesNotListHasNoPlace() {
        val entry = entry("Collection: Beacon Films", item("a"), item("b"))
        assertEquals("Beacon Films", CollectionLine.of(entry, item("z"), false))
    }

    @Test
    fun onlyANamedCollectionHasTheLine() {
        for (type in listOf("movie", "show", "lineup")) {
            assertEquals("", line(entry("Wild Current", item("a"), item("b")).put("type", type), 0))
        }
        assertEquals("", line(entry(JSONObject.NULL, item("a"), item("b")), 0))
    }
}
