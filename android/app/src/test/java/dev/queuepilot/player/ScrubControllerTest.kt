package dev.queuepilot.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrubControllerTest {
    @Test
    fun tapBurstStacksWithinWindowAndResetsAfter() {
        var now = 1_000L
        val scrub = ScrubController { now }
        val bounds = ScrubController.Bounds(durationMs = 3_600_000L)

        assertEquals(110_000L, scrub.tap(1, 10_000L, 100_000L, bounds))
        now += 400L
        assertEquals(120_000L, scrub.tap(1, 10_000L, 100_000L, bounds))
        now += 799L
        assertEquals(110_000L, scrub.tap(-1, 10_000L, 100_000L, bounds))

        // After 800 ms gap, a new burst anchors on the player's fresh position.
        now += 801L
        assertEquals(210_000L, scrub.tap(1, 10_000L, 200_000L, bounds))
    }

    @Test
    fun holdAcceleratesThroughTiersAndResetsOnDirectionChange() {
        var now = 0L
        val scrub = ScrubController { now }
        val bounds = ScrubController.Bounds(durationMs = 7_200_000L) // 2 hour movie

        scrub.holdRepeat(1, 60_000L, bounds)
        assertEquals("2×", scrub.speedLabel)
        assertTrue(scrub.isHolding)

        now = 1_600L
        scrub.holdRepeat(1, 60_000L, bounds)
        assertEquals("4×", scrub.speedLabel)

        now = 3_100L
        scrub.holdRepeat(1, 60_000L, bounds)
        assertEquals("8×", scrub.speedLabel)

        now = 4_600L
        scrub.holdRepeat(1, 60_000L, bounds)
        assertEquals("16×", scrub.speedLabel)

        now = 6_200L
        scrub.holdRepeat(1, 60_000L, bounds)
        assertEquals("32×", scrub.speedLabel)
        assertEquals(360.0, ScrubController.tierFor(6_200L, 7_200_000L).speedSecPerSec, 0.01)

        // Changing direction resets tier back to 2×.
        now = 6_300L
        scrub.holdRepeat(-1, 60_000L, bounds)
        assertEquals("2×", scrub.speedLabel)
    }

    @Test
    fun clampsToSectionFloorAndEnd() {
        val scrub = ScrubController { 0L }
        val bounds = ScrubController.Bounds(
            durationMs = 1_000_000L,
            floorMs = 120_000L,
            endMs = 300_000L
        )

        assertEquals(120_000L, scrub.tap(-1, 30_000L, 125_000L, bounds))
        scrub.reset()
        assertEquals(300_000L, scrub.tap(1, 30_000L, 290_000L, bounds))
    }

    @Test
    fun commitAndCancelBehaveDeterministically() {
        var now = 500L
        val scrub = ScrubController { now }
        val bounds = ScrubController.Bounds(durationMs = 600_000L)

        assertNull(scrub.commit())
        assertNull(scrub.cancel())

        scrub.tap(1, 10_000L, 50_000L, bounds)
        now += 200L
        scrub.tap(1, 10_000L, 50_000L, bounds)
        assertEquals(70_000L, scrub.commit())
        assertFalse(scrub.isHolding)

        assertEquals(50_000L, scrub.cancel())
        assertFalse(scrub.isScrubbing)
    }
}
