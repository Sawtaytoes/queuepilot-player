package dev.queuepilot.player

import org.json.JSONObject

/**
 * The line under a title that names the collection the item comes from: "Beacon Films Collection ·
 * 2 of 3". A queue holds a collection as one entry, so when a film ends the next film takes its
 * place on the page. Without this line the new card reads as the film that just played.
 */
internal object CollectionLine {
    /** The server titles a collection's entry "Collection: <name>". */
    private const val PREFIX = "Collection: "

    /**
     * The line for [item] of [entry], or empty when the entry is not a collection. The place counts
     * the entry's films, watched ones included. It is left out where it would mislead: a collection
     * that holds episodes, one with a single film, and a list the server cut short ([isTruncated]).
     */
    fun of(entry: JSONObject, item: JSONObject, isTruncated: Boolean): String {
        if (entry.optString("type") != "collection") return ""
        val name = QueueDetail.text(entry, "title").removePrefix(PREFIX).trim()
        if (name.isEmpty()) return ""
        val items = entry.optJSONArray("items")
        val films = (0 until (items?.length() ?: 0)).mapNotNull { items?.optJSONObject(it) }
        val place = films.indexOfFirst { key(it) == key(item) } + 1
        val isCounted =
            !isTruncated && films.size > 1 && place > 0 &&
                films.all { it.optString("type") == "movie" }
        return if (isCounted) "$name · $place of ${films.size}" else name
    }

    private fun key(item: JSONObject) = QueueDetail.text(item, "ratingKey")
}
