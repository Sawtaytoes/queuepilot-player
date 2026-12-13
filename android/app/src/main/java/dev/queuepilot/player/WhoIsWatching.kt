package dev.queuepilot.player

import android.content.Intent
import android.os.Bundle
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ComposeView
import androidx.core.content.edit
import org.json.JSONObject

/**
 * Who's watching, the first screen at a cold start and one press from Home. [WatchingFlow] holds
 * its logic; this class answers the flow with the queue loader, the stored filter, and the photo
 * threads. "Show" stores the choice as `queue-people`, the filter Home already reads, and opens
 * Home; Back leaves the choice as it was.
 */
@androidx.media3.common.util.UnstableApi
internal class WhoIsWatching(private val host: MainActivity) {
    /** The screen on show, so a recreated activity can bring back its choice. */
    private var flow: WatchingFlow? = null

    /** The choice to show at the next [open], from a recreated activity's saved state. */
    private var restored: WatchingChoice? = null

    /**
     * Whether this start of the activity asks first ([WatchingStart.isAsked]). [state] is the
     * saved state Android hands a recreated activity, or null.
     */
    fun isAskedAtStart(intent: Intent?, state: Bundle?, isNewProcess: Boolean): Boolean {
        val wasOpen = state?.getBoolean(OPEN_KEY) == true
        val isAsked =
            WatchingStart.isAsked(
                host.profile != null,
                origin(),
                state == null && RemoteQueueStart.queueIdOf(intent) != null,
                state != null,
                isNewProcess,
                wasOpen
            )
        restored =
            state?.getStringArrayList(CHOICE_KEY)?.takeIf { isAsked && wasOpen }
                ?.let { WatchingChoice(it.toSet()) }
        return isAsked
    }

    /** Keeps Who's watching and its choice on screen across a recreated activity. */
    fun save(out: Bundle) {
        val shown = flow?.takeIf { host.current?.kind() == "who" } ?: return
        out.putBoolean(OPEN_KEY, true)
        out.putStringArrayList(CHOICE_KEY, ArrayList(shown.state.choice.people))
    }

    private fun origin(): String = host.prefs().getString("queue-origin", "") ?: ""

    fun open() {
        val origin = origin()
        val back = restored
        restored = null
        flow = null
        if (origin.isEmpty()) {
            host.home()
            return
        }
        val saved =
            WatchingChoice(host.prefs().getStringSet("queue-people", emptySet()).orEmpty().toSet())
        // The emulator check reads this line to know Android recreated the screen.
        if (back != null) android.util.Log.i(MainActivity.QUEUE_LOG, "Who's watching restored")
        val shown = WatchingFlow(saved, Source(origin, host.generation), back ?: saved)
        flow = shown
        host.setContentView(
            ComposeView(host).apply {
                setContent {
                    QueuePilotTvTheme(scale = host.ui.scale) {
                        WhoIsWatchingScreen(
                            state = shown.state,
                            onPick = shown::pick,
                            onShow = { show(shown.state.choice) }
                        )
                    }
                }
            }
        )
        shown.start()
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

    /** The app's answers to one drawing of the screen; [request] is its generation. */
    private inner class Source(private val origin: String, private val request: Int) :
        WatchingSource {
        override val isCurrent: Boolean get() = request == host.generation

        override fun lists(
            loaded: (all: JSONObject, shown: JSONObject?) -> Unit,
            failed: () -> Unit
        ) {
            host.queueLoader.loadLiveQueueLists(origin, { all, shown -> loaded(all, shown) }) {
                failed()
            }
        }

        override fun queues(people: Set<String>, loaded: (JSONObject) -> Unit, failed: () -> Unit) {
            host.queueLoader.fetchQueues(origin, people, { loaded(it) }) { failed() }
        }

        override fun store(choice: WatchingChoice) = this@WhoIsWatching.store(choice)

        override fun faces(people: List<WatchingPerson>, answered: (String, ImageBitmap?) -> Unit) {
            for (person in people) {
                AvatarImage.background {
                    val face =
                        if (!isCurrent) {
                            null
                        } else {
                            try {
                                val path =
                                    "/api/native/people/" + PlexAccount.encode(person.id) +
                                        "/avatar"
                                MainActivity.portrait(
                                    AvatarImage.get(PlexCatalog.url(origin, path))
                                )
                            } catch (_: Exception) {
                                null
                            }
                        }
                    val image = face?.asImageBitmap()
                    host.runOnUiThread { answered(person.id, image) }
                }
            }
        }

        override fun later(attempt: Int, work: () -> Unit) {
            val delay = QueueList.liveRetryDelayMs(attempt)
            // Leaving the screen removes every callback (MainActivity.reset).
            if (delay >= 0) host.handler.postDelayed({ work() }, delay)
        }
    }

    private companion object {
        const val OPEN_KEY = "who-open"
        const val CHOICE_KEY = "who-choice"
    }
}
