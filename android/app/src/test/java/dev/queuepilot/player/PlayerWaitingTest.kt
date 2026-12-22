package dev.queuepilot.player

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerWaitingTest {
    @Test
    fun aShortWaitSaysNothing() {
        assertEquals("", WaitingText.note(0, 0))
        assertEquals("", WaitingText.note(900, 5))
        assertEquals("", WaitingText.note(14_999, 0))
    }

    @Test
    fun aLongWaitSaysSo() {
        assertEquals("Still waiting for the video", WaitingText.note(15_000, 0))
        assertEquals("Still waiting for the video", WaitingText.note(60_000, 1))
    }

    @Test
    fun aServerThatKeepsRefusingIsNamed() {
        val refused = "The media server stopped sending this video. Trying again…"
        assertEquals(refused, WaitingText.note(1_000, 2))
        assertEquals(refused, WaitingText.note(30_000, 4))
    }

    @Test
    fun refusalsCountOnlyWhileNoVideoArrives() {
        val refusals = Refusals()
        refusals.add(PlexDataSource.RefusedException(503), 40_000)
        // The player heard late of the last of the first load.
        refusals.add(PlexDataSource.RefusedException(503), 40_300)
        assertEquals(2, refusals.count(40_300))
        // A retry worked, so a wait minutes later is not the server's refusal.
        assertEquals(0, refusals.count(95_000))
        refusals.add(PlexDataSource.RefusedException(503), 95_000)
        assertEquals(1, refusals.count(95_000))
    }

    @Test
    fun forgottenRefusalsDoNotComeBackAtTheSamePlace() {
        val refusals = Refusals()
        refusals.add(PlexDataSource.RefusedException(503), 0)
        refusals.add(PlexDataSource.RefusedException(503), 0)
        refusals.forget()
        assertEquals(0, refusals.count(0))
    }

    @Test
    fun onlyHttp503Counts() {
        val refusals = Refusals()
        refusals.add(PlexDataSource.RefusedException(404), 0)
        refusals.add(IOException("timeout"), 0)
        assertEquals(0, refusals.count(0))
    }
}
