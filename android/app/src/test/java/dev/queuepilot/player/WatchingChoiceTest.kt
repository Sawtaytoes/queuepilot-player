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

    @Test
    fun aColdStartAsksOnlyWhenSignedInAndConnected() {
        val origin = "http://queuepilot.test"
        assertTrue(WatchingStart.isAsked(true, origin, "android.intent.action.MAIN"))
        assertTrue(WatchingStart.isAsked(true, origin, null))
        assertFalse(WatchingStart.isAsked(false, origin, null))
        assertFalse(WatchingStart.isAsked(true, "", null))
    }

    @Test
    fun aQueueStartFromTheRemoteNeverStopsToAsk() {
        assertFalse(WatchingStart.isAsked(true, "http://queuepilot.test", RemoteQueueStart.ACTION))
    }
}
