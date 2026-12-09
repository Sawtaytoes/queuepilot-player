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

/** When a cold start asks Who's watching first. */
@androidx.media3.common.util.UnstableApi
internal object WatchingStart {
    /**
     * Only when a Plex profile is signed in and QueuePilot is connected ([origin] is its address).
     * A queue start from a card or the remote ([action] is RemoteQueueStart.ACTION) plays at once.
     */
    fun isAsked(isSignedIn: Boolean, origin: String, action: String?): Boolean =
        isSignedIn && origin.isNotEmpty() && action != RemoteQueueStart.ACTION
}
