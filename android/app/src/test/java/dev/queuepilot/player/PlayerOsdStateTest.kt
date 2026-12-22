package dev.queuepilot.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerOsdStateTest {
    private fun timelineWith(isScrubbing: Boolean, isSkipBurst: Boolean) = PlayerOsdState().apply {
        mode = OsdMode.Controls
        focusZone = FocusZone.Timeline
        this.isScrubbing = isScrubbing
        this.isSkipBurst = isSkipBurst
    }

    @Test
    fun skipButtonBurstIsNoTimelineScrubForTheKeys() {
        val burst = timelineWith(isScrubbing = true, isSkipBurst = true).keyState()
        assertFalse(burst.isTimelineScrubbing)
        assertEquals(
            PlayerKeyAction.TogglePlayPause,
            PlayerKeys.handle(burst, PlayerKey.Center, isDown = true, repeatCount = 0)
        )
        assertEquals(
            PlayerKeyAction.HideControls,
            PlayerKeys.handle(burst, PlayerKey.Back, isDown = true, repeatCount = 0)
        )
        assertEquals(
            PlayerKeyAction.HideControls,
            PlayerKeys.handle(burst, PlayerKey.Up, isDown = true, repeatCount = 0)
        )
    }

    @Test
    fun timelineTapsStillCountAsAScrub() {
        val taps = timelineWith(isScrubbing = true, isSkipBurst = false).keyState()
        assertTrue(taps.isTimelineScrubbing)
        assertEquals(
            PlayerKeyAction.CommitTimelineScrub,
            PlayerKeys.handle(taps, PlayerKey.Center, isDown = true, repeatCount = 0)
        )
        assertEquals(
            PlayerKeyAction.CancelTimelineScrub,
            PlayerKeys.handle(taps, PlayerKey.Back, isDown = true, repeatCount = 0)
        )
    }
}
