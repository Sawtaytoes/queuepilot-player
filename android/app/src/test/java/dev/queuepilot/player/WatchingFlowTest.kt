package dev.queuepilot.player

import androidx.compose.ui.graphics.ImageBitmap
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Who's watching's logic against a hand-driven QueuePilot: each request waits until the test
 * answers or fails it, so the order of answers, a late answer, and a failure are all chosen here.
 * Invented people and queues.
 */
class WatchingFlowTest {
    private class Asked(val people: Set<String>?, val loaded: Any, val failed: () -> Unit)

    private class FakeSource : WatchingSource {
        override var isCurrent = true
        val lists = ArrayList<Asked>()
        val queues = ArrayList<Asked>()
        val stored = ArrayList<WatchingChoice>()
        val faced = ArrayList<String>()
        val later = ArrayList<Pair<Int, () -> Unit>>()

        override fun lists(
            loaded: (all: JSONObject, shown: JSONObject?) -> Unit,
            failed: () -> Unit
        ) {
            lists += Asked(null, loaded, failed)
        }

        override fun queues(people: Set<String>, loaded: (JSONObject) -> Unit, failed: () -> Unit) {
            queues += Asked(people, loaded, failed)
        }

        override fun store(choice: WatchingChoice) {
            stored += choice
        }

        override fun faces(people: List<WatchingPerson>, answered: (String, ImageBitmap?) -> Unit) {
            for (person in people) {
                faced += person.id
                answered(person.id, null)
            }
        }

        override fun later(attempt: Int, work: () -> Unit) {
            later += attempt to work
        }

        @Suppress("UNCHECKED_CAST")
        fun answerLists(index: Int, all: JSONObject, shown: JSONObject?) =
            (lists[index].loaded as (JSONObject, JSONObject?) -> Unit)(all, shown)

        @Suppress("UNCHECKED_CAST")
        fun answerQueues(index: Int, list: JSONObject) =
            (queues[index].loaded as (JSONObject) -> Unit)(list)
    }

    private val people = JSONArray()
        .put(JSONObject().put("id", "ada").put("displayName", "Ada"))
        .put(JSONObject().put("id", "grace").put("displayName", "Grace"))

    /** A list of [count] invented queues, all Ada's; [isSaved] marks it as the saved copy. */
    private fun list(count: Int, isSaved: Boolean = false): JSONObject {
        val queues = JSONArray()
        repeat(count) { i ->
            queues.put(JSONObject().put("title", "Queue $i").put("people", JSONArray().put("ada")))
        }
        val list = JSONObject().put("queues", queues).put("people", people)
        if (isSaved) list.put("cached", true)
        return list
    }

    private fun flow(saved: Set<String> = emptySet(), source: FakeSource = FakeSource()) =
        WatchingFlow(WatchingChoice(saved), source).also { it.start() } to source

    @Test
    fun everyoneShowsTheFullListAndItsPeople() {
        val (flow, source) = flow()
        source.answerLists(0, list(5), list(5))
        assertEquals(listOf("Ada", "Grace"), flow.state.people.map { it.name })
        assertEquals(5, flow.state.queues?.size)
        assertFalse(flow.state.isSaved)
        assertEquals(listOf("ada", "grace"), source.faced)
    }

    @Test
    fun theListsAndTheFullListFailingSaysQueuePilotIsUnavailable() {
        val (flow, source) = flow(setOf("ada"))
        source.lists[0].failed()
        // The full list alone is asked for next, so a refused person cannot hide everyone.
        assertEquals(emptySet<String>(), source.queues.single().people)
        assertFalse(flow.state.isUnavailable)
        source.queues[0].failed()
        assertTrue(flow.state.isUnavailable)
        assertTrue(flow.state.people.isEmpty())
    }

    @Test
    fun aFailedListForThePeopleStillShowsThemFromTheFullList() {
        val gone = JSONObject().put("queues", JSONArray()).put(
            "people",
            JSONArray().put(JSONObject().put("id", "grace").put("displayName", "Grace"))
        )
        val (flow, source) = flow(setOf("ada", "grace"))
        source.lists[0].failed()
        source.answerQueues(0, gone)
        assertFalse(flow.state.isUnavailable)
        // Ada is no longer listed, so she leaves the choice and the stored filter.
        assertEquals(WatchingChoice(setOf("grace")), flow.state.choice)
        assertEquals(listOf(WatchingChoice(setOf("grace"))), source.stored)
    }

    @Test
    fun aCountThatFailsSaysQueuePilotIsUnavailable() {
        val (flow, source) = flow()
        source.answerLists(0, list(5), list(5))
        flow.pick(WatchingChoice(setOf("ada")))
        assertNull(flow.state.queues)
        source.queues[0].failed()
        assertTrue(flow.state.isUnavailable)
    }

    @Test
    fun aLateCountForAnEarlierChoiceIsDropped() {
        val (flow, source) = flow()
        source.answerLists(0, list(5), list(5))
        flow.pick(WatchingChoice(setOf("ada")))
        flow.pick(WatchingChoice(setOf("ada", "grace")))
        source.answerQueues(1, list(2))
        source.answerQueues(0, list(4))
        assertEquals(2, flow.state.queues?.size)
        // A late failure of the earlier choice changes nothing either.
        source.queues[0].failed()
        assertFalse(flow.state.isUnavailable)
    }

    @Test
    fun anAnswerAfterTheScreenHasGoneChangesNothing() {
        val (flow, source) = flow()
        source.isCurrent = false
        source.answerLists(0, list(5), list(5))
        assertTrue(flow.state.people.isEmpty())
        assertNull(flow.state.queues)
        source.lists[0].failed()
        assertTrue(source.queues.isEmpty())
    }

    @Test
    fun aSavedListThatAnswersAfterTheLiveOneIsIgnored() {
        val (flow, source) = flow()
        source.answerLists(0, list(5), list(5))
        source.answerLists(0, list(3, isSaved = true), list(3, isSaved = true))
        assertEquals(5, flow.state.queues?.size)
        assertFalse(flow.state.isSaved)
    }

    @Test
    fun theSavedNoteForThePickedPeopleGoesWhenTheLiveListArrives() {
        // The full list is live, but the list for Ada comes from the saved copy.
        val (flow, source) = flow(setOf("ada"))
        source.answerLists(0, list(5), list(3, isSaved = true))
        assertTrue(flow.state.isSaved)
        assertEquals(3, flow.state.queues?.size)
        // The loader keeps asking (QueueLoader.stateOf) and answers again with both live.
        source.answerLists(0, list(5), list(4))
        assertFalse(flow.state.isSaved)
        assertEquals(4, flow.state.queues?.size)
    }

    @Test
    fun aSavedCountIsAskedAgainUntilALiveAnswerClearsItsNote() {
        val (flow, source) = flow()
        source.answerLists(0, list(5), list(5))
        flow.pick(WatchingChoice(setOf("ada")))
        source.answerQueues(0, list(3, isSaved = true))
        assertTrue(flow.state.isSaved)
        assertEquals(3, flow.state.queues?.size)
        val (attempt, retry) = source.later.single()
        assertEquals(0, attempt)
        retry()
        // The saved queues stay on screen while the retry is asked.
        assertEquals(3, flow.state.queues?.size)
        source.answerQueues(1, list(4))
        assertFalse(flow.state.isSaved)
        assertEquals(4, flow.state.queues?.size)
    }

    @Test
    fun aRetryForAnEarlierChoiceAsksNothing() {
        val (flow, source) = flow()
        source.answerLists(0, list(5), list(5))
        flow.pick(WatchingChoice(setOf("ada")))
        source.answerQueues(0, list(3, isSaved = true))
        flow.pick(WatchingChoice.EVERYONE)
        source.later.single().second()
        assertEquals(1, source.queues.size)
        assertEquals(5, flow.state.queues?.size)
    }

    @Test
    fun aRecreatedScreenShowsItsChoiceAndAsksForItsCount() {
        val source = FakeSource()
        val flow =
            WatchingFlow(WatchingChoice(emptySet()), source, WatchingChoice(setOf("grace")))
        flow.start()
        source.answerLists(0, list(5), list(5))
        assertEquals(WatchingChoice(setOf("grace")), flow.state.choice)
        assertEquals(setOf("grace"), source.queues.single().people)
        // The stored filter is unchanged until "Show".
        assertTrue(source.stored.isEmpty())
    }
}
