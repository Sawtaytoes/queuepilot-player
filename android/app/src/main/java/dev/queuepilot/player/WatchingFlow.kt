package dev.queuepilot.player

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import org.json.JSONObject

/** One QueuePilot person as Who's watching lists them. */
internal data class WatchingPerson(val id: String, val name: String)

/** One queue in the summary under the faces: its title and the ids of its people. */
internal data class WatchingQueue(val title: String, val people: List<String>)

/** What Who's watching shows. The screen reads it; [WatchingFlow] writes it. */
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
 * What Who's watching asks of the app: QueuePilot's lists, the stored choice, the photos, and a
 * timer. [WhoIsWatching] answers with the queue loader and the main thread; the unit tests answer
 * by hand, so they can fail a request or answer it late. Every answer comes on the main thread.
 */
internal interface WatchingSource {
    /** False once the screen that asked has gone, so a late answer changes nothing. */
    val isCurrent: Boolean

    /**
     * The full list, and the list for the stored people ([shown], null when only the full list
     * could be read). It answers again when a saved copy gives way to the live list.
     */
    fun lists(loaded: (all: JSONObject, shown: JSONObject?) -> Unit, failed: () -> Unit)

    /** The list for [people]: QueuePilot's answer, or its saved copy marked `cached`. */
    fun queues(people: Set<String>, loaded: (JSONObject) -> Unit, failed: () -> Unit)

    /** Stores the choice as the people filter Home reads. */
    fun store(choice: WatchingChoice)

    /** Downloads each person's photo; [answered] runs once per person, with null for none. */
    fun faces(people: List<WatchingPerson>, answered: (String, ImageBitmap?) -> Unit)

    /** Runs [work] after the backoff for [attempt] (QueueList.liveRetryDelayMs), until it ends. */
    fun later(attempt: Int, work: () -> Unit)
}

/**
 * Who's watching's logic. It lists QueuePilot's people from `GET /api/native/queues`, and the
 * count under the faces is QueuePilot's own answer for `?people=`, so the engine stays the
 * authority for which queues fit. A saved copy on screen is asked for again until a live answer
 * replaces it, and its note goes with it.
 */
internal class WatchingFlow(
    /** The stored people filter, which the loader's [WatchingSource.lists] answers for. */
    private val saved: WatchingChoice,
    private val source: WatchingSource,
    /** The choice on screen when Android recreated the screen, else the stored one. */
    shown: WatchingChoice = saved
) {
    val state = WatchingState(shown)

    /** The newest count request; an older answer is dropped. */
    private var asked = 0

    /** Every queue, which is Everyone's list, and whether it is the saved copy. */
    private var everyone: List<WatchingQueue>? = null
    private var isEveryoneSaved = false

    /** Photos asked for and not yet answered, so a second list does not ask for them again. */
    private val asking = mutableSetOf<String>()

    /** Once a live list is on screen, a saved copy that answers later is older: it is ignored. */
    private var isLiveShown = false

    fun start() {
        source.lists(
            { all, shown -> if (source.isCurrent) listed(all, shown) },
            ::listsFailed
        )
    }

    /** A press on a person or on Everyone. */
    fun pick(choice: WatchingChoice) {
        state.choice = choice
        count()
    }

    /**
     * [shown] is QueuePilot's list for the stored choice, or null when only the full list came. It
     * can run twice: with the saved copy and then the live list, or after a failed retry.
     */
    private fun listed(all: JSONObject, shown: JSONObject?) {
        val isLive = !all.optBoolean("cached")
        if (isLiveShown && !isLive) return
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
            if (isLive && stored != saved) source.store(stored)
        }
        // A photo that failed with the saved list is asked again with the live one.
        val faceless = people.filter { it.id !in state.faces && asking.add(it.id) }
        if (faceless.isNotEmpty()) {
            source.faces(faceless) { id, image ->
                asking.remove(id)
                if (image != null && source.isCurrent) state.faces[id] = image
            }
        }
        state.people = people
        everyone = queuesOf(all)
        isEveryoneSaved = !isLive
        // The loader answers for the stored choice; any other choice is asked again. Live queues
        // already on screen for an unchanged choice are kept, so nothing flashes.
        if (shown != null && !saved.isEveryone && state.choice == saved) {
            ++asked
            state.isSaved = shown.optBoolean("cached")
            state.queues = queuesOf(shown)
        } else if (state.choice != before || state.queues == null || state.isSaved ||
            state.choice.isEveryone
        ) {
            count()
        }
    }

    /**
     * The full list can arrive while the list for the stored people fails, as when QueuePilot
     * refuses a person it no longer lists. Ask for the full list alone, so the people still show
     * and a removed person leaves the choice.
     */
    private fun listsFailed() {
        if (!source.isCurrent || state.people.isNotEmpty()) return
        source.queues(
            emptySet(),
            { all -> if (source.isCurrent) listed(all, null) },
            { if (source.isCurrent && state.people.isEmpty()) state.isUnavailable = true }
        )
    }

    /** Asks QueuePilot which queues fit the choice on screen. Everyone needs no question. */
    private fun count(attempt: Int = 0) {
        val ask = ++asked
        val choice = state.choice
        if (choice.isEveryone) {
            if (everyone != null) state.isUnavailable = false
            state.isSaved = isEveryoneSaved
            state.queues = everyone
            return
        }
        if (attempt == 0) state.queues = null
        state.isUnavailable = false
        source.queues(
            choice.people,
            { shown ->
                if (ask == asked && source.isCurrent) {
                    val isSaved = shown.optBoolean("cached")
                    state.isSaved = isSaved
                    state.queues = queuesOf(shown)
                    // The saved copy stays on screen, with its note, until a live answer.
                    if (isSaved) {
                        source.later(attempt) {
                            if (ask == asked && source.isCurrent) count(attempt + 1)
                        }
                    }
                }
            },
            { if (ask == asked && source.isCurrent) state.isUnavailable = true }
        )
    }

    companion object {
        fun peopleOf(list: JSONObject): List<WatchingPerson> {
            val people = list.optJSONArray("people") ?: return emptyList()
            return (0 until people.length()).mapNotNull { i ->
                val person = people.optJSONObject(i) ?: return@mapNotNull null
                val id = person.optString("id")
                // optString answers "null" for a JSON null, so a missing name falls back to the id.
                val name = if (person.isNull("displayName")) "" else person.optString("displayName")
                if (id.isEmpty()) null else WatchingPerson(id, name.ifEmpty { id })
            }
        }

        fun queuesOf(list: JSONObject): List<WatchingQueue> {
            val queues = list.optJSONArray("queues") ?: return emptyList()
            return (0 until queues.length()).mapNotNull { i ->
                val queue = queues.optJSONObject(i) ?: return@mapNotNull null
                val people = queue.optJSONArray("people")
                val ids = (0 until (people?.length() ?: 0)).map { people?.optString(it).orEmpty() }
                WatchingQueue(queue.optString("title", "Movies & Shows"), ids)
            }
        }
    }
}
