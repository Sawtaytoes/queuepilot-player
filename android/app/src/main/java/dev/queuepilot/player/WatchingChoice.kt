package dev.queuepilot.player

/**
 * Who is watching: Everyone, or some QueuePilot people (not Plex profiles). The choice is stored
 * as the `queue-people` set that Home and Watching already filter by; an empty set is Everyone.
 * Everyone is the default. Picking a person ends Everyone, and removing the last person turns
 * Everyone back on, so the choice is never empty of meaning.
 */
internal data class WatchingChoice(val people: Set<String>) {
    val isEveryone: Boolean get() = people.isEmpty()

    /** Adds the person, or removes them; removing the last person is Everyone again. */
    fun toggle(id: String): WatchingChoice {
        val next = if (id in people) people - id else people + id
        return WatchingChoice(next)
    }

    /** Is this person picked? Under Everyone, nobody is picked by name. */
    fun isPicked(id: String): Boolean = id in people

    /**
     * Only the people QueuePilot still lists. A saved person who was removed from QueuePilot is
     * dropped; when nobody is left, the choice is Everyone.
     */
    fun within(known: Collection<String>): WatchingChoice {
        val listed = people.filterTo(LinkedHashSet()) { it in known }
        return WatchingChoice(listed)
    }

    companion object {
        val EVERYONE = WatchingChoice(emptySet())
    }
}

/** The words on Who's watching, kept here so the unit tests read the same text as the screen. */
internal object WatchingText {
    /**
     * An audience line with each of [names] cut to its first word, for a narrow column: "Ada
     * Byron, Grace +2" is "Ada, Grace +2". A first word that two people share is not cut, so nobody
     * is ambiguous. Only a whole entry is cut, so a name inside a longer name stays as it is.
     */
    fun shorten(audience: String, names: List<String>): String {
        val firsts = names.groupingBy { first(it) }.eachCount()
        val known = names.mapTo(HashSet()) { it.trim() }
        val more = MORE.find(audience)?.value.orEmpty()
        return audience.removeSuffix(more).split(", ").joinToString(", ") { entry ->
            val name = entry.trim()
            if (name in known && firsts[first(name)] == 1) first(name) else entry
        } + more
    }

    /** The "+2" after an audience's third name. */
    private val MORE = Regex(""" \+\d+$""")

    private fun first(name: String): String = name.trim().substringBefore(' ')

    /** "Ada", "Ada and Grace", "Ada, Grace, and Lin". */
    fun names(names: List<String>): String = when (names.size) {
        0 -> "Everyone"
        1 -> names[0]
        2 -> "${names[0]} and ${names[1]}"
        else -> names.dropLast(1).joinToString(", ") + ", and " + names.last()
    }

    /**
     * The line under the faces. [count] is how many queues QueuePilot lists for the choice, or
     * null while it is still being asked; [names] are the picked people's names.
     */
    fun summary(count: Int?, isEveryone: Boolean, names: List<String>): String {
        val who = names(names)
        return when {
            count == null -> if (isEveryone) "Finding your queues…" else "Finding queues for $who…"
            isEveryone && count == 0 -> "No queues yet. Create one in QueuePilot."
            isEveryone -> if (count == 1) "1 queue" else "All $count queues"
            count == 0 -> "No queue includes $who"
            count == 1 -> "1 queue fits $who"
            else -> "$count queues fit $who"
        }
    }

    /** The button that goes to Home with this choice. */
    fun show(count: Int?, isEveryone: Boolean): String = when {
        count == null -> "Show queues"
        count == 0 -> "Show Home"
        count == 1 -> "Show 1 queue"
        isEveryone -> "Show all $count queues"
        else -> "Show $count queues"
    }
}

/**
 * When the activity asks Who's watching first. A card or remote start plays at once. A return
 * from Recents to the app while it still runs resumes where it was. A cold start, which is a new
 * process, asks, also when Android brings back a task whose first intent was a remote start.
 */
@androidx.media3.common.util.UnstableApi
internal object WatchingStart {
    /** Whether this process has started the activity before: false only for its first start. */
    private var hasStarted = false

    /** True the first time a process asks, and false after: the start of a new process. */
    fun claimProcess(): Boolean {
        val isNew = !hasStarted
        hasStarted = true
        return isNew
    }

    /**
     * [isSignedIn]: a Plex profile is signed in; [origin]: QueuePilot's address, empty when it is
     * not connected; [isRemoteStart]: the intent is a new card or remote start
     * (RemoteQueueStart.queueIdOf), never one replayed from Recents; [isRecreated]: Android
     * recreated the activity from saved state; [isNewProcess]: this is the process's first start
     * ([claimProcess]); [wasOpen]: Who's watching was on screen when the old activity was saved.
     */
    fun isAsked(
        isSignedIn: Boolean,
        origin: String,
        isRemoteStart: Boolean,
        isRecreated: Boolean,
        isNewProcess: Boolean,
        wasOpen: Boolean
    ): Boolean = when {
        !isSignedIn || origin.isEmpty() -> false
        isRemoteStart -> false
        isNewProcess || !isRecreated -> true
        else -> wasOpen
    }
}
