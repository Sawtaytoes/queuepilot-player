package dev.queuepilot.player

import android.content.Intent
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ComposeView
import androidx.core.content.edit
import org.json.JSONObject

/** One QueuePilot person as Who's watching lists them. */
internal data class WatchingPerson(val id: String, val name: String)

/** One queue in the summary under the faces: its title and the ids of its people. */
internal data class WatchingQueue(val title: String, val people: List<String>)

/** What Who's watching shows. The screen reads it; [WhoIsWatching] writes it. */
@Stable
internal class WatchingState(choice: WatchingChoice) {
    var choice by mutableStateOf(choice)

    /** QueuePilot's people, in its order. Empty until the queue list arrives. */
    var people by mutableStateOf(emptyList<WatchingPerson>())

    /** The queues QueuePilot lists for [choice], or null while it is being asked. */
    var queues by mutableStateOf<List<WatchingQueue>?>(null)

    /** QueuePilot could not be reached and had no saved copy. */
    var isUnavailable by mutableStateOf(false)

    /** The queues on screen are the TV's saved copy, because QueuePilot did not answer. */
    var isSaved by mutableStateOf(false)

    /** Each person's photo, by id, once it has loaded. A person without one shows a letter. */
    val faces = mutableStateMapOf<String, ImageBitmap>()

    fun nameOf(id: String): String = people.firstOrNull { it.id == id }?.name ?: id

    fun pickedNames(): List<String> = people.filter { choice.isPicked(it.id) }.map { it.name }
}

/**
 * Who's watching, the first screen at a cold start and one press from Home. It lists QueuePilot's
 * people from `GET /api/native/queues`. The count under the faces is QueuePilot's own answer for
 * `?people=`, so the engine stays the authority for which queues fit. "Show" stores the choice as
 * `queue-people`, the filter Home already reads, and opens Home; Back leaves the choice as it was.
 */
@androidx.media3.common.util.UnstableApi
internal class WhoIsWatching(private val host: MainActivity) {
    /** The newest count request; an older answer is dropped. */
    private var asked = 0

    /** Whether the Everyone list on screen is the saved copy. */
    private var isEveryoneSaved = false

    /**
     * Whether a cold start asks first: only when a Plex profile is signed in and QueuePilot is
     * connected. A start from a card or the remote never stops here; it plays at once.
     */
    fun isAskedAtStart(intent: Intent?): Boolean =
        WatchingStart.isAsked(host.profile != null, origin(), intent?.action)

    private fun origin(): String = host.prefs().getString("queue-origin", "") ?: ""

    fun open() {
        val origin = origin()
        if (origin.isEmpty()) {
            host.home()
            return
        }
        val saved =
            WatchingChoice(host.prefs().getStringSet("queue-people", emptySet()).orEmpty().toSet())
        val state = WatchingState(saved)
        isEveryoneSaved = false
        val request = host.generation
        var everyone: List<WatchingQueue>? = null
        host.setContentView(
            ComposeView(host).apply {
                setContent {
                    QueuePilotTvTheme(scale = host.ui.scale) {
                        WhoIsWatchingScreen(
                            state = state,
                            onPick = { choice ->
                                state.choice = choice
                                count(origin, state, request, everyone)
                            },
                            onShow = { show(state.choice) }
                        )
                    }
                }
            }
        )
        // Photos asked for and not yet answered, so a second list does not ask for them again.
        val asking = mutableSetOf<String>()
        // Once a live list is on screen, a saved copy that answers later is older, so it is ignored.
        var isLiveShown = false
        // [shown] is QueuePilot's list for the stored choice, or null when only the full list came.
        // It can run twice: with the saved copy and then the live list, or after a failed retry.
        val listed = listed@{ all: JSONObject, shown: JSONObject? ->
            val isLive = !all.optBoolean("cached")
            if (isLiveShown && !isLive) return@listed
            isLiveShown = isLive || isLiveShown
            state.isUnavailable = false
            val people = peopleOf(all)
            val before = state.choice
            if (people.isNotEmpty()) {
                val ids = people.map { it.id }
                state.choice = state.choice.within(ids)
                // A person QueuePilot no longer lists leaves the stored filter too, so Home's
                // ?people= request does not fail on them after Back.
                val stored = saved.within(ids)
                if (isLive && stored != saved) store(stored)
            }
            // A photo that failed with the saved list is asked again with the live one.
            val faceless = people.filter { it.id !in state.faces && asking.add(it.id) }
            loadFaces(origin, faceless, state, request) { asking.remove(it) }
            state.people = people
            everyone = queuesOf(all)
            isEveryoneSaved = !isLive
            // The loader answers for the stored choice; any other choice is asked again. Live
            // queues already on screen for an unchanged choice are kept, so nothing flashes.
            if (shown != null && !saved.isEveryone && state.choice == saved) {
                ++asked
                state.isSaved = shown.optBoolean("cached")
                state.queues = queuesOf(shown)
            } else if (state.choice != before || state.queues == null || state.isSaved ||
                state.choice.isEveryone
            ) {
                count(origin, state, request, everyone)
            }
        }
        host.queueLoader.loadLiveQueueLists(
            origin,
            { all, shown -> if (request == host.generation) listed(all, shown) },
            failed@{
                if (request != host.generation || state.people.isNotEmpty()) return@failed
                // The full list can arrive while the list for the stored people fails, as when
                // QueuePilot refuses a person it no longer lists. Ask for the full list alone,
                // so the people still show and a removed person leaves the choice.
                host.queueLoader.fetchQueues(
                    origin,
                    emptySet(),
                    { all -> if (request == host.generation) listed(all, null) },
                    {
                        if (request == host.generation && state.people.isEmpty()) {
                            state.isUnavailable = true
                        }
                    }
                )
            }
        )
    }

    /** Asks QueuePilot which queues fit the choice on screen. Everyone needs no question. */
    private fun count(
        origin: String,
        state: WatchingState,
        request: Int,
        everyone: List<WatchingQueue>?
    ) {
        val ask = ++asked
        val choice = state.choice
        if (choice.isEveryone) {
            if (everyone != null) state.isUnavailable = false
            state.isSaved = isEveryoneSaved
            state.queues = everyone
            return
        }
        state.queues = null
        state.isUnavailable = false
        host.queueLoader.fetchQueues(
            origin,
            choice.people,
            { shown ->
                if (ask == asked && request == host.generation) {
                    state.isSaved = shown.optBoolean("cached")
                    state.queues = queuesOf(shown)
                }
            },
            {
                if (ask == asked && request == host.generation) state.isUnavailable = true
            }
        )
    }

    private fun show(choice: WatchingChoice) {
        store(choice)
        host.home()
    }

    private fun store(choice: WatchingChoice) {
        host.prefs().edit {
            if (choice.isEveryone) {
                remove("queue-people")
            } else {
                putStringSet("queue-people", HashSet(choice.people))
            }
        }
    }

    private fun loadFaces(
        origin: String,
        people: List<WatchingPerson>,
        state: WatchingState,
        request: Int,
        answered: (String) -> Unit
    ) {
        for (person in people) {
            host.network.execute {
                val face =
                    try {
                        val path = "/api/native/people/" + PlexAccount.encode(person.id) + "/avatar"
                        MainActivity.portrait(AvatarImage.get(PlexCatalog.url(origin, path)))
                    } catch (_: Exception) {
                        null
                    }
                val image = face?.asImageBitmap()
                host.runOnUiThread {
                    answered(person.id)
                    if (image != null && request == host.generation) state.faces[person.id] = image
                }
            }
        }
    }

    private fun peopleOf(list: JSONObject): List<WatchingPerson> {
        val people = list.optJSONArray("people") ?: return emptyList()
        return (0 until people.length()).mapNotNull { i ->
            val person = people.optJSONObject(i) ?: return@mapNotNull null
            val id = person.optString("id")
            // optString answers "null" for a JSON null, so a missing name falls back to the id.
            val name = if (person.isNull("displayName")) "" else person.optString("displayName")
            if (id.isEmpty()) null else WatchingPerson(id, name.ifEmpty { id })
        }
    }

    private fun queuesOf(list: JSONObject): List<WatchingQueue> {
        val queues = list.optJSONArray("queues") ?: return emptyList()
        return (0 until queues.length()).mapNotNull { i ->
            val queue = queues.optJSONObject(i) ?: return@mapNotNull null
            val people = queue.optJSONArray("people")
            val ids = (0 until (people?.length() ?: 0)).map { people?.optString(it).orEmpty() }
            WatchingQueue(queue.optString("title", "Movies & Shows"), ids)
        }
    }
}
