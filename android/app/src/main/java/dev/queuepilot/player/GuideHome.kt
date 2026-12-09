package dev.queuepilot.player

import android.os.SystemClock
import android.text.format.DateFormat
import android.view.Gravity
import android.widget.FrameLayout
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ComposeView
import java.time.ZoneId
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import org.json.JSONArray
import org.json.JSONObject

/**
 * The TV-guide Home: one row per queue QueuePilot lists for the people watching, each asked for
 * from `GET /api/native/guide/:setId` on its own, so rows fill in as they answer. Rows are read
 * again whenever Home is drawn and before the server forgets their seed ([GuideFreshness]).
 * The state outlives each drawing, so coming back shows the last rows and place at once.
 */
@androidx.media3.common.util.UnstableApi
internal class GuideHome(private val host: MainActivity) : GuideActions {
    private var state = GuideState()
    private val scheduler = GuideScheduler()

    /** The profile and server the state belongs to; another one starts a fresh state. */
    private var owner = ""
    private var shownAt = -1
    private val rows: ExecutorService =
        Executors.newFixedThreadPool(3) { task ->
            Thread(task, "guide-rows").apply { isDaemon = true }
        }

    /** Photos asked for and not yet answered, so a second list does not ask for them again. */
    private val asking = mutableSetOf<String>()

    private fun origin(): String = host.prefs().getString("queue-origin", "") ?: ""

    /** Whether Home is the guide: a Plex profile is signed in and QueuePilot is connected. */
    fun isShown(): Boolean = host.profile != null && origin().isNotEmpty()

    fun open() {
        val origin = origin()
        val key = host.activeId + "|" + origin
        val watching = watching()
        if (key != owner) {
            owner = key
            state = GuideState()
            scheduler.clear()
            asking.clear()
        } else if (watching.people.map { it.id }.toSet() !=
            state.watching.people.map { it.id }.toSet()
        ) {
            // New people: their queues start from the top, with the rows already read kept.
            val before = state
            state = GuideState()
            state.cells.putAll(before.cells)
            state.faces.putAll(before.faces)
            state.names = before.names
        } else {
            // Coming back: the place is kept, and the rows are read again behind it.
            state.isPlaceKept = state.queues.isNotEmpty() || state.tiles > 0
        }
        shownAt = host.generation
        state.isFocusPlaced = false
        state.nowMs = System.currentTimeMillis()
        state.watching = watching
        val screen = state
        val view =
            ComposeView(host).apply {
                setContent {
                    QueuePilotTvTheme(scale = host.ui.scale) { GuideScreen(screen, this@GuideHome) }
                }
            }
        val frame = FrameLayout(host)
        frame.addView(view, FrameLayout.LayoutParams(-1, -1))
        // Starting a queue reports here, as every screen's status line does.
        host.status = host.ui.text("", 14, TvUi.MUTED)
        host.status.setPadding(0, 0, host.dp(28), host.dp(14))
        frame.addView(
            host.status,
            FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END)
        )
        host.shell("Home", frame)
        loadQueues(origin)
        loadContinue()
        host.handler.postDelayed(::tick, TICK_MS)
    }

    private fun isOpen(): Boolean = shownAt == host.generation && host.current?.kind() == "home"

    /**
     * Back on Home: from a later block, or a timeline scrolled away from Now, it goes back to the
     * row's first block and Now. Returns false when focus is already there, so Back reaches the
     * rail.
     */
    fun back(): Boolean {
        if (!isOpen()) return false
        val focus = state.focus as? GuideFocus.Block ?: return false
        if (focus.index == 0 && state.offset == 0f) return false
        state.offset = 0f
        state.focus = GuideFocus.Block(focus.id, 0)
        state.focusAsked++
        return true
    }

    private fun watching(): GuideWatching {
        val picked = host.prefs().getStringSet("queue-people", emptySet()).orEmpty()
        val people = peopleOf(host.queuePeople)
        val chosen = people.filter { it.id in picked }
        return GuideWatching(chosen.ifEmpty { picked.sorted().map { WatchingPerson(it, it) } })
    }

    private fun loadQueues(origin: String) {
        val request = host.generation
        host.queueLoader.loadLiveQueueLists(
            origin,
            { all, shown -> if (request == host.generation) listed(origin, all, shown) },
            failed@{
                if (request != host.generation) return@failed
                if (state.queues.isEmpty()) {
                    state.notice =
                        "QueuePilot couldn't be reached. Your library is still here, and " +
                        "Watching still changes the people."
                } else {
                    state.unreachable()
                }
            }
        )
    }

    private fun listed(origin: String, all: JSONObject, shown: JSONObject) {
        val isSaved = all.optBoolean("cached")
        val list = shown.optJSONArray("queues") ?: JSONArray()
        val queues =
            (0 until list.length()).mapNotNull { i -> list.optJSONObject(i) }.map { json ->
                host.knownQueues[json.optString("id")] = json
                GuideQueue(
                    id = json.optString("id"),
                    title = json.optString("title", "Movies & Shows"),
                    audience = host.queueCards.queueAudience(json),
                    people = ids(json.optJSONArray("people")),
                    kind = json.optString("kind"),
                    playsAs = QueueList.playsAs(json.optString("playsAs")),
                    json = json
                )
            }
        state.totalQueues = all.optJSONArray("queues")?.length() ?: queues.size
        state.queues = queues
        state.watching = watching()
        state.names = peopleOf(host.queuePeople).associate { it.id to it.name }
        state.notice =
            when {
                isSaved -> "Saved queues · reconnect to start playback"

                queues.isEmpty() && state.totalQueues == 0 ->
                    "No queues yet. Create one in QueuePilot."

                queues.isEmpty() ->
                    "No queue includes ${state.watching.label}. Choose Change to pick other people."

                else -> null
            }
        loadFaces(
            origin,
            queues.flatMap {
                it.people.take(3)
            } + state.watching.people.map { it.id }
        )
        val ids = queues.map { it.id }
        scheduler.setOrder(ids)
        if (isSaved) {
            for (id in ids) if (state.cells[id] == null) state.cells[id] = GuideCell.Saved
            return
        }
        for (id in ids) if (state.cells[id] == GuideCell.Saved) state.cells.remove(id)
        scheduler.request(ids)
        pump()
    }

    /** Sends the waiting row requests that fit, visible rows first. */
    private fun pump() {
        if (!isOpen()) {
            scheduler.cancelWaiting()
            return
        }
        val origin = origin()
        for (send in scheduler.next(state.visible)) {
            rows.execute {
                var failure: String? = null
                val answer =
                    try {
                        val path = "/api/native/guide/" + PlexAccount.encode(send.id)
                        val json =
                            NativeQueueApi.request(
                                origin,
                                path,
                                null,
                                "X-Plex-Profile-Token",
                                host.profileProof()
                            )
                        GuideJson.answer(json)
                    } catch (error: Exception) {
                        failure = error.message
                        null
                    }
                // Every send reports back, even after the profile changed: it frees its place,
                // and the scheduler drops an answer sent before the change.
                host.runOnUiThread { arrived(send, answer, failure) }
            }
        }
    }

    private fun arrived(send: GuideSend, answer: GuideAnswer?, failure: String?) {
        if (scheduler.finished(send)) {
            val at = SystemClock.elapsedRealtime()
            val row = answer?.row
            val before = state.cells[send.id]
            state.cells[send.id] =
                when {
                    row != null -> GuideCell.Loaded(row, at)

                    answer?.error != null -> GuideCell.Failed(answer.error, at)

                    // QueuePilot did not answer: a row already shown stays, with its own age,
                    // so the next tick reads it again.
                    before is GuideCell.Loaded -> before

                    else ->
                        GuideCell.Failed(
                            failure ?: "QueuePilot couldn't be reached. Try again later.",
                            at
                        )
                }
            state.nowMs = System.currentTimeMillis()
        }
        pump()
    }

    /** Every 30 seconds while Home shows: the clock, and rows past their age read again. */
    private fun tick() {
        if (!isOpen()) return
        state.nowMs = System.currentTimeMillis()
        val now = SystemClock.elapsedRealtime()
        val stale =
            state.queues.map { it.id }.filter { id ->
                when (val cell = state.cells[id]) {
                    is GuideCell.Loaded -> GuideFreshness.isStale(cell.fetchedAtMs, now)
                    is GuideCell.Failed -> GuideFreshness.isStale(cell.fetchedAtMs, now)
                    else -> false
                }
            }
        if (stale.isNotEmpty()) {
            scheduler.request(stale)
            pump()
        }
        host.handler.postDelayed(::tick, TICK_MS)
    }

    override fun visibleRows(ids: List<String>) {
        state.visible = ids.toSet()
    }

    private fun loadContinue() {
        // The cards already shown stay while they reload, so a card keeps its focus on return.
        if (state.tiles == 0) state.continueNote = "Finding your next episode…"
        state.source = host.profile?.optString("serverName").orEmpty()
        host.fetch(
            "/library/onDeck",
            { entries, _ ->
                state.continues =
                    (0 until entries.length()).mapNotNull { entries.optJSONObject(it) }
                        .map { PlexCatalog.Entry.fromJson(it) }
                state.continueNote = ""
            },
            {
                if (state.tiles == 0) {
                    state.continueNote = "Continue watching is unavailable right now."
                }
            }
        )
    }

    private fun loadFaces(origin: String, ids: List<String>) {
        for (id in ids.distinct()) {
            if (id in state.faces || !asking.add(id)) continue
            val owned = owner
            host.network.execute {
                val face =
                    try {
                        val path = "/api/native/people/" + PlexAccount.encode(id) + "/avatar"
                        MainActivity.portrait(AvatarImage.get(PlexCatalog.url(origin, path)))
                    } catch (_: Exception) {
                        null
                    }
                val image = face?.asImageBitmap()
                host.runOnUiThread {
                    if (owned != owner) return@runOnUiThread
                    asking.remove(id)
                    if (image != null) state.faces[id] = image
                }
            }
        }
    }

    override fun changePeople() {
        host.navigate(Screen("who"))
    }

    override fun play(id: String, index: Int) {
        val queue = state.queue(id) ?: return
        val row = (state.cell(id) as? GuideCell.Loaded)?.row
        val item = row?.items?.getOrNull(index)
        when {
            row == null && queue.json.optBoolean("isLocked") ->
                host.nativeQueuePlayback.startNativeQueue(queue.json)

            row == null || row.isEmpty || item == null -> openQueue(id, null)

            index == 0 -> host.nativeQueuePlayback.startNativeQueue(queue.json)

            row.isPicks && item.entryKey.isNotEmpty() && item.ratingKey.isNotEmpty() -> {
                val start =
                    JSONObject()
                        .put("entryKey", item.entryKey)
                        .put("ratingKey", item.ratingKey)
                        .put("mode", "continue")
                if (item.plexServer.isNotEmpty()) start.put("plexServer", item.plexServer)
                host.fullQueueFocus = item.ratingKey
                host.nativeQueuePlayback.startNativeQueue(queue.json, start)
            }

            // A Rules queue chooses its own titles, so it cannot start from one: its full
            // queue opens on the title instead.
            else -> openQueue(id, item.ratingKey)
        }
    }

    override fun openQueue(id: String) {
        openQueue(id, null)
    }

    private fun openQueue(id: String, ratingKey: String?) {
        val queue = state.queue(id) ?: return
        host.fullQueueScreen.openFullQueue(queue.json)
        if (ratingKey != null) host.fullQueueFocus = ratingKey
    }

    override fun openTile(index: Int) {
        val entry = state.continues?.getOrNull(index) ?: return
        host.navigate(Screen("details", "", "", entry))
    }

    override fun toRail(): Boolean = host.focusRail()

    /** Stops the row requests' threads, when the activity ends. */
    fun close() {
        rows.shutdownNow()
    }

    override fun clock(ms: Long): String =
        GuideText.clock(ms, ZoneId.systemDefault(), DateFormat.is24HourFormat(host))

    override fun day(ms: Long): String = GuideText.day(ms, ZoneId.systemDefault())

    override fun art(thumb: String, width: Int, height: Int, done: (ImageBitmap) -> Unit) {
        if (thumb.isEmpty()) return
        val request = host.generation
        ArtworkLoader.load(
            host,
            host.server(),
            host.token(),
            thumb,
            ARTWORK_WIDTH,
            width,
            height,
            { request == host.generation }
        ) { done(it.asImageBitmap()) }
    }

    private companion object {
        const val TICK_MS = 30_000L

        /** The derivative the media server makes: wide enough for a backdrop at 1080p. */
        const val ARTWORK_WIDTH = 960

        fun ids(list: JSONArray?): List<String> =
            (0 until (list?.length() ?: 0)).map { list?.optString(it).orEmpty() }
                .filter { it.isNotEmpty() }

        fun peopleOf(list: JSONArray?): List<WatchingPerson> =
            (0 until (list?.length() ?: 0)).mapNotNull { i ->
                val person = list?.optJSONObject(i) ?: return@mapNotNull null
                val id = person.optString("id")
                val name = if (person.isNull("displayName")) "" else person.optString("displayName")
                if (id.isEmpty()) null else WatchingPerson(id, name.ifEmpty { id })
            }
    }
}
