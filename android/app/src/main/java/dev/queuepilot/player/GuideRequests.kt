package dev.queuepilot.player

/** One row request to send: the queue, and the number that marks it as that row's newest. */
internal data class GuideSend(val id: String, val token: Int)

/**
 * Which guide rows to ask QueuePilot for, and which answers to show. Rows are asked for in screen
 * order, the visible rows first, at most [maxInFlight] at a time: the server reads Plex for each
 * row, and three at once was the fastest it measured. A row has at most one request out: when it
 * is asked for again while one is out, the new request waits for that answer, so a row's answers
 * arrive in the order they were sent. After [clear], as when the TV's profile changes, an answer
 * to a request sent before it no longer counts, and only the newest request's answer is shown.
 * Call [finished] for every send, even one that was cancelled, as in a `finally` block: a send
 * holds its place until then. A visible row waiting on its own answer leaves its place to the
 * next row, so three places stay busy. Not thread-safe; use it on one thread.
 */
internal class GuideScheduler(private val maxInFlight: Int = 3) {
    private var order: List<String> = emptyList()
    private val waiting = LinkedHashSet<String>()
    private val newest = HashMap<String, Int>()
    private val sent = HashMap<Int, String>()

    /** Requests sent before [clear]: still out on the network, so each still takes a place. */
    private val abandoned = HashSet<Int>()
    private var lastToken = 0

    /** The rows on screen, top to bottom. A waiting row that left the screen is not sent. */
    fun setOrder(ids: List<String>) {
        order = ids
        waiting.retainAll(ids.toSet())
    }

    /** Asks for these rows, again if they were asked for before. A waiting row keeps its place. */
    fun request(ids: Collection<String>) {
        waiting.addAll(ids.filter { it in order })
    }

    /** Sends nothing more until rows are asked for again, as when the viewer leaves Home. */
    fun cancelWaiting() {
        waiting.clear()
    }

    /**
     * Forgets every row, waiting or out. Answers to requests sent before now are not shown, and
     * each row may be sent again as soon as a place is free; a request still out keeps its place
     * until it answers.
     */
    fun clear() {
        waiting.clear()
        abandoned += sent.keys
        sent.clear()
        newest.clear()
    }

    /** Whether the row's newest request has not answered yet, sent or waiting. */
    fun isAsking(id: String): Boolean = id in waiting || newest[id]?.let { it in sent } == true

    private fun isOut(id: String): Boolean = newest[id]?.let { it in sent } == true

    /**
     * The requests to send now, up to the free places: first the waiting rows in [visible], in
     * screen order, then the rest in screen order. A row whose request is still out waits.
     */
    fun next(visible: Set<String>): List<GuideSend> {
        val sends = mutableListOf<GuideSend>()
        while (sent.size + abandoned.size < maxInFlight && waiting.isNotEmpty()) {
            val ready = order.filter { it in waiting && !isOut(it) }
            val id = ready.firstOrNull { it in visible } ?: ready.firstOrNull() ?: break
            waiting.remove(id)
            val token = ++lastToken
            newest[id] = token
            sent[token] = id
            sends += GuideSend(id, token)
        }
        return sends
    }

    /**
     * A request answered, or failed. Returns true when its answer is the row's newest and should
     * be shown; an answer to a request sent before [clear] returns false.
     */
    fun finished(send: GuideSend): Boolean {
        abandoned.remove(send.token)
        val isOurs = sent.remove(send.token) != null
        return isOurs && newest[send.id] == send.token
    }
}

/**
 * When a row is read again. QueuePilot keeps a row's seed for this TV for 10 minutes, so a plain
 * start within that time plays what the row showed. Home asks again at 9 minutes, before the seed
 * lapses, and whenever the viewer comes back to Home.
 */
internal object GuideFreshness {
    const val MAX_AGE_MS = 9 * 60_000L

    fun isStale(fetchedAtMs: Long, nowMs: Long): Boolean = nowMs - fetchedAtMs >= MAX_AGE_MS

    /** Returns which queue ids need a guide-row read: all on full refresh, else missing/stale. */
    fun rowsToRead(
        ids: List<String>,
        cells: Map<String, GuideCell>,
        nowMs: Long,
        refreshAll: Boolean
    ): List<String> {
        if (refreshAll) return ids
        return ids.filter { id ->
            when (val cell = cells[id]) {
                null, GuideCell.Loading, GuideCell.Saved -> true
                is GuideCell.Failed -> isStale(cell.fetchedAtMs, nowMs)
                is GuideCell.Loaded -> isStale(cell.fetchedAtMs, nowMs)
            }
        }
    }
}
