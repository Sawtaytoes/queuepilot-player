package dev.queuepilot.player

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
}
