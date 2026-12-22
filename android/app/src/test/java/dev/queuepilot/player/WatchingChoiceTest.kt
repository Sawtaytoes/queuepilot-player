package dev.queuepilot.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchingChoiceTest {
    @Test
    fun everyoneIsTheDefaultAndPicksNobodyByName() {
        val choice = WatchingChoice.EVERYONE
        assertTrue(choice.isEveryone)
        assertFalse(choice.isPicked("ada"))
        // The stored filter for Everyone is the empty set Home already reads as "all queues".
        assertEquals(emptySet<String>(), choice.people)
    }

    @Test
    fun pickingAPersonClearsEveryone() {
        val choice = WatchingChoice.EVERYONE.toggle("ada")
        assertFalse(choice.isEveryone)
        assertTrue(choice.isPicked("ada"))
        assertEquals(setOf("ada"), choice.people)
    }

    @Test
    fun enterTogglesEachPersonAndKeepsTheOthers() {
        val both = WatchingChoice.EVERYONE.toggle("ada").toggle("grace")
        assertEquals(setOf("ada", "grace"), both.people)
        val one = both.toggle("ada")
        assertEquals(setOf("grace"), one.people)
        assertFalse(one.isEveryone)
    }

    @Test
    fun removingTheLastPersonTurnsEveryoneBackOn() {
        val choice = WatchingChoice.EVERYONE.toggle("ada").toggle("ada")
        assertTrue(choice.isEveryone)
        assertEquals(WatchingChoice.EVERYONE, choice)
    }

    @Test
    fun everyoneIsTheSameChoiceHoweverItIsReached() {
        // Choosing Everyone replaces the people; so does removing each picked person in turn.
        val picked = WatchingChoice.EVERYONE.toggle("ada").toggle("grace")
        val cleared = picked.toggle("grace").toggle("ada")
        assertEquals(WatchingChoice.EVERYONE, cleared)
        assertFalse(cleared.isPicked("ada") || cleared.isPicked("grace"))
        assertEquals(setOf("lin"), cleared.toggle("lin").people)
    }

    @Test
    fun aPersonQueuePilotNoLongerListsIsDropped() {
        val saved = WatchingChoice(setOf("ada", "gone"))
        assertEquals(setOf("ada"), saved.within(listOf("ada", "grace")).people)
        assertTrue(WatchingChoice(setOf("gone")).within(listOf("ada")).isEveryone)
    }

    @Test
    fun namesUseTheOxfordComma() {
        assertEquals("Ada", WatchingText.names(listOf("Ada")))
        assertEquals("Ada and Grace", WatchingText.names(listOf("Ada", "Grace")))
        assertEquals("Ada, Grace, and Lin", WatchingText.names(listOf("Ada", "Grace", "Lin")))
    }

    @Test
    fun summarySaysHowManyQueuesFit() {
        assertEquals("All 5 queues", WatchingText.summary(5, true, emptyList()))
        assertEquals("1 queue", WatchingText.summary(1, true, emptyList()))
        assertEquals(
            "No queues yet. Create one in QueuePilot.",
            WatchingText.summary(0, true, emptyList())
        )
        assertEquals("4 queues fit Ada", WatchingText.summary(4, false, listOf("Ada")))
        assertEquals(
            "1 queue fits Ada and Grace",
            WatchingText.summary(1, false, listOf("Ada", "Grace"))
        )
        assertEquals("No queue includes Grace", WatchingText.summary(0, false, listOf("Grace")))
        assertEquals("Finding queues for Ada…", WatchingText.summary(null, false, listOf("Ada")))
    }

    @Test
    fun theButtonNamesTheCountItShows() {
        assertEquals("Show all 5 queues", WatchingText.show(5, true))
        assertEquals("Show 4 queues", WatchingText.show(4, false))
        assertEquals("Show 1 queue", WatchingText.show(1, false))
        assertEquals("Show Home", WatchingText.show(0, false))
        assertEquals("Show queues", WatchingText.show(null, false))
    }

    private val origin = "http://queuepilot.test"

    /** A start of the activity, by default a launcher start in a new process. */
    private fun asks(
        isSignedIn: Boolean = true,
        origin: String = this.origin,
        isRemoteStart: Boolean = false,
        isRecreated: Boolean = false,
        isNewProcess: Boolean = true,
        wasOpen: Boolean = false
    ) = WatchingStart.isAsked(isSignedIn, origin, isRemoteStart, isRecreated, isNewProcess, wasOpen)

    @Test
    fun aColdStartAsksOnlyWhenSignedInAndConnected() {
        assertTrue(asks())
        assertFalse(asks(isSignedIn = false))
        assertFalse(asks(origin = ""))
    }

    @Test
    fun aQueueStartFromTheRemoteNeverStopsToAsk() {
        assertFalse(asks(isRemoteStart = true))
        // Also when the process was already running behind another app.
        assertFalse(asks(isRemoteStart = true, isNewProcess = false))
    }

    @Test
    fun aNewProcessAsksEvenWhenAndroidRestoresTheOldScreen() {
        // Recents after Android ended the process: the activity comes back from saved state,
        // with the remote start as its first intent, which no longer counts as a start.
        assertTrue(asks(isRecreated = true))
        assertTrue(asks(isRecreated = true, wasOpen = true))
    }

    @Test
    fun aRecreatedActivityInARunningProcessResumesWhereItWas() {
        assertFalse(asks(isRecreated = true, isNewProcess = false))
        // Who's watching was open, as when the system font size changes: it comes back.
        assertTrue(asks(isRecreated = true, isNewProcess = false, wasOpen = true))
    }

    @Test
    fun aRemoteStartIntentReplayedFromRecentsIsNotAStart() {
        assertEquals(
            null,
            RemoteQueueStart.queueIdOf(RemoteQueueStart.ACTION, RemoteQueueStart.ENTRY, "q1", true)
        )
        assertEquals(
            "q1",
            RemoteQueueStart.queueIdOf(RemoteQueueStart.ACTION, RemoteQueueStart.ENTRY, "q1", false)
        )
    }

    @Test
    fun onlyAProcessFirstStartClaimsIt() {
        // The JVM test process may have claimed it already; after any claim, it stays claimed.
        WatchingStart.claimProcess()
        assertFalse(WatchingStart.claimProcess())
    }

    @Test
    fun aNarrowColumnShowsFirstNamesWhereTheyTellPeopleApart() {
        val people = listOf("Ada Byron", "Grace", "Lin Park", "Lin Ochoa")
        assertEquals("Ada, Grace", WatchingText.shorten("Ada Byron, Grace", people))
        assertEquals("Ada, Lin Park", WatchingText.shorten("Ada Byron, Lin Park", people))
        assertEquals("Anybody", WatchingText.shorten("Anybody", people))
        assertEquals("Ada Byron", WatchingText.shorten("Ada Byron", emptyList()))
        assertEquals("Ada, Grace +2", WatchingText.shorten("Ada Byron, Grace +2", people))
    }

    @Test
    fun aNameInsideALongerNameIsNotCut() {
        val people = listOf("Ann Lee", "Mary Ann Lee", "Mary Jane")
        assertEquals("Mary Ann Lee, Ann", WatchingText.shorten("Mary Ann Lee, Ann Lee", people))
        assertEquals("Ada", WatchingText.shorten(" Ada Byron ", listOf("Ada Byron ", "Grace")))
    }
}
