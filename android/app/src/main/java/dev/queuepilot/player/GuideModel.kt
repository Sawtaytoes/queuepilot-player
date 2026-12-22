package dev.queuepilot.player

import org.json.JSONArray
import org.json.JSONObject

/** How a queue's next sitting ends after its listed items (QueuePilot's `sitting.end`). */
internal enum class GuideEnd {
    /** The Playback Length is reached: "Stops after this movie". */
    LENGTH,

    /** The queue has nothing more: "Queue ends after 3 episodes", or an empty row. */
    QUEUE,

    /** The Playback Length is infinite: "Keeps playing until you stop". */
    INFINITE,

    /** QueuePilot adds items as the sitting plays, up to the Playback Length. */
    MORE;

    companion object {
        /** An end this TV does not know yet reads as [MORE]: the row promises nothing it can't. */
        fun of(value: String): GuideEnd = when (value) {
            "length" -> LENGTH
            "queue" -> QUEUE
            "infinite" -> INFINITE
            else -> MORE
        }
    }
}

/** An item's pictures, as paths on its own media server. An empty string is no picture. */
internal data class GuideArt(
    val thumb: String = "",
    val parentThumb: String = "",
    val grandparentThumb: String = "",
    val art: String = ""
) {
    /**
     * The picture for a wide guide block: an episode's own still, else its show's backdrop; a
     * movie's backdrop, else its poster.
     */
    fun forBlock(isEpisode: Boolean): String = if (isEpisode) {
        thumb.ifEmpty { art }.ifEmpty { grandparentThumb }.ifEmpty { parentThumb }
    } else {
        art.ifEmpty { thumb }
    }

    /** The picture behind the top information area: a backdrop first. */
    fun forBackdrop(): String = art.ifEmpty { thumb }.ifEmpty { grandparentThumb }
}

/** One item of a queue's next sitting, in play order. */
internal data class GuideItem(
    val title: String,
    val type: String,
    val show: String = "",
    val season: Int? = null,
    val episode: Int? = null,
    val year: Int? = null,
    val durationMs: Long = 0,
    val offsetMs: Long = 0,
    val state: String = "unwatched",
    val art: GuideArt = GuideArt(),
    val ratingKey: String = "",
    val serverId: String = "",
    val plexServer: String = "",
    val entryKey: String = "",
    /** The show's identity on its server ([GuideJson.showKey]); empty when it is not known. */
    val showKey: String = ""
) {
    val isEpisode: Boolean get() = type == "episode" && show.isNotBlank()

    /** The show for an episode, else the item's own title: what a guide block names first. */
    val name: String get() = if (isEpisode) show.trim() else title

    /**
     * Whether [other] is an episode of the same show as this one: the same name, and the same
     * show identity when both carry one, so two shows that share a name stay two shows. An item
     * without an identity falls back to the name.
     */
    fun isSameShow(other: GuideItem): Boolean =
        isEpisode && other.isEpisode && name == other.name &&
            (showKey.isEmpty() || other.showKey.isEmpty() || showKey == other.showKey)

    /** What is left to watch: an item in progress resumes from its offset. */
    val remainingMs: Long
        get() {
            val duration = durationMs.coerceAtLeast(0)
            return duration - offsetMs.coerceIn(0, duration)
        }
}

/** A queue's next sitting: the items a plain start plays first, and how the sitting ends. */
internal data class GuideRow(
    val kind: String,
    val playbackLength: Int?,
    val unit: String,
    val count: Int,
    val end: GuideEnd,
    val items: List<GuideItem>,
    val isRestartPending: Boolean = false
) {
    val isEmpty: Boolean get() = items.isEmpty()

    /** A Picks queue can start at a chosen item; a Rules queue chooses its own order. */
    val isPicks: Boolean get() = kind == "picks"
}

/** One answer of `GET /api/native/guide/:setId`: a row, or why the queue has none. */
internal data class GuideAnswer(val id: String, val row: GuideRow?, val error: String?)

/** Reads QueuePilot's guide JSON. Missing fields fall back, so an older server still draws. */
internal object GuideJson {
    fun answer(json: JSONObject): GuideAnswer {
        val id = text(json, "id")
        val guide = json.optJSONObject("guide")
        val row = guide?.let { row(it) }
        val error = text(json, "error").ifEmpty { null }
        return GuideAnswer(
            id,
            row,
            if (row == null) error ?: "QueuePilot sent no lineup for this queue." else null
        )
    }

    fun row(guide: JSONObject): GuideRow {
        val sitting = guide.optJSONObject("sitting") ?: JSONObject()
        val items = items(guide.optJSONArray("items"))
        return GuideRow(
            kind = text(guide, "kind").ifEmpty { "picks" },
            playbackLength = number(sitting, "playbackLength"),
            unit = text(sitting, "unit").ifEmpty { "items" },
            count = number(sitting, "count") ?: items.size,
            end = GuideEnd.of(text(sitting, "end")),
            items = items,
            isRestartPending = guide.optBoolean("isRestartPending")
        )
    }

    private fun items(list: JSONArray?): List<GuideItem> {
        if (list == null) return emptyList()
        return (0 until list.length()).mapNotNull { i -> list.optJSONObject(i)?.let { item(it) } }
    }

    fun item(json: JSONObject): GuideItem {
        val art = json.optJSONObject("artwork") ?: JSONObject()
        return GuideItem(
            title = text(json, "title"),
            type = text(json, "type").ifEmpty { "movie" },
            show = text(json, "show"),
            season = number(json, "season"),
            episode = number(json, "episode"),
            year = number(json, "year"),
            durationMs = long(json, "durationMs").coerceAtLeast(0),
            offsetMs = long(json, "offsetMs").coerceAtLeast(0),
            state = text(json, "state").ifEmpty { "unwatched" },
            art = GuideArt(
                text(art, "thumb"),
                text(art, "parentThumb"),
                text(art, "grandparentThumb"),
                text(art, "art")
            ),
            ratingKey = text(json, "ratingKey"),
            serverId = text(json, "serverId"),
            plexServer = text(json, "plexServer"),
            entryKey = text(json, "entryKey"),
            showKey = showKey(json, art)
        )
    }

    /** A show's picture on Plex is under its own id: `/library/metadata/<id>/thumb/<time>`. */
    private val SHOW_PICTURE = Regex("""^/library/metadata/([^/?]+)/""")

    /**
     * An episode's show, as "<server>/<id>": QueuePilot's `grandparentRatingKey` when it sends one,
     * else the show's id in the path of its picture (`artwork.grandparentThumb`), else empty.
     */
    fun showKey(json: JSONObject, art: JSONObject): String {
        val id =
            text(json, "grandparentRatingKey").ifEmpty {
                SHOW_PICTURE.find(text(art, "grandparentThumb"))?.groupValues?.get(1).orEmpty()
            }
        return if (id.isEmpty()) "" else text(json, "serverId") + "/" + id
    }

    /** A list of ids, as a queue's `people`; empty ids are left out. */
    fun ids(list: JSONArray?): List<String> =
        (0 until (list?.length() ?: 0)).map { list?.optString(it).orEmpty() }
            .filter { it.isNotEmpty() }

    /** Every queue's id, in the server's order. */
    fun queueIds(json: JSONObject): List<String> {
        val list = json.optJSONArray("queues")
        return (0 until (list?.length() ?: 0)).map {
            list?.optJSONObject(it)?.optString("id").orEmpty()
        }
    }

    /** QueuePilot's `people`, each by id and name; a person with no name is named by the id. */
    fun people(list: JSONArray?): List<WatchingPerson> =
        (0 until (list?.length() ?: 0)).mapNotNull { i ->
            val person = list?.optJSONObject(i) ?: return@mapNotNull null
            val id = text(person, "id")
            if (id.isEmpty()) {
                null
            } else {
                WatchingPerson(
                    id,
                    text(person, "displayName").ifEmpty {
                        id
                    }
                )
            }
        }

    /** A string field; JSON null and a missing field are both empty (optString says "null"). */
    private fun text(json: JSONObject, key: String): String =
        if (json.isNull(key)) "" else json.optString(key)

    private fun number(json: JSONObject, key: String): Int? =
        if (json.isNull(key)) null else (json.opt(key) as? Number)?.toInt()

    private fun long(json: JSONObject, key: String): Long =
        if (json.isNull(key)) 0 else (json.opt(key) as? Number)?.toLong() ?: 0
}
