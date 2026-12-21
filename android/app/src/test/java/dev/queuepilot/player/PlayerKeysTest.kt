package dev.queuepilot.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerKeysTest {
    private fun hidden(
        hasSkipPrompt: Boolean = false,
        isHoldingSeek: Boolean = false,
        mode: OsdMode = OsdMode.Hidden
    ) = PlayerKeyState(
        mode = mode,
        focusZone = FocusZone.Transport,
        hasSkipPrompt = hasSkipPrompt,
        isSkipPromptFocused = hasSkipPrompt,
        isTimelineScrubbing = false,
        isHoldingSeek = isHoldingSeek,
        popover = null
    )

    @Test
    fun hiddenLeftRightTapAndHoldAndRelease() {
        assertEquals(
            PlayerKeyAction.InstantSkip(-1),
            PlayerKeys.handle(hidden(), PlayerKey.Left, isDown = true, repeatCount = 0)
        )
        assertEquals(
            PlayerKeyAction.InstantSkip(1),
            PlayerKeys.handle(hidden(), PlayerKey.Right, isDown = true, repeatCount = 0)
        )
        assertEquals(
            PlayerKeyAction.HoldScrub(1),
            PlayerKeys.handle(
                hidden(mode = OsdMode.SeekHud),
                PlayerKey.Right,
                isDown = true,
                repeatCount = 1
            )
        )
        assertEquals(
            PlayerKeyAction.CommitHoldScrub,
            PlayerKeys.handle(
                hidden(mode = OsdMode.SeekHud, isHoldingSeek = true),
                PlayerKey.Right,
                isDown = false,
                repeatCount = 0
            )
        )
    }

    @Test
    fun hiddenCenterUpDownAndBack() {
        assertEquals(
            PlayerKeyAction.ShowControlsPlayPause,
            PlayerKeys.handle(hidden(), PlayerKey.Center, isDown = true, repeatCount = 0)
        )
        assertEquals(
            PlayerKeyAction.TriggerSkipMarker,
            PlayerKeys.handle(
                hidden(hasSkipPrompt = true),
                PlayerKey.Center,
                isDown = true,
                repeatCount = 0
            )
        )
        assertEquals(
            PlayerKeyAction.DismissSkipMarker,
            PlayerKeys.handle(
                hidden(hasSkipPrompt = true),
                PlayerKey.Back,
                isDown = true,
                repeatCount = 0
            )
        )
        assertEquals(
            PlayerKeyAction.ExitPlayer,
            PlayerKeys.handle(hidden(), PlayerKey.Back, isDown = true, repeatCount = 0)
        )
        assertEquals(
            PlayerKeyAction.ShowControlsTimeline,
            PlayerKeys.handle(hidden(), PlayerKey.Up, isDown = true, repeatCount = 0)
        )
        assertEquals(
            PlayerKeyAction.ShowRows,
            PlayerKeys.handle(hidden(), PlayerKey.Down, isDown = true, repeatCount = 0)
        )
    }

    @Test
    fun globalMediaAndHardwareKeysIgnoreRepeats() {
        assertEquals(
            PlayerKeyAction.TogglePlayPause,
            PlayerKeys.handle(hidden(), PlayerKey.PlayPause, isDown = true, repeatCount = 0)
        )
        assertEquals(
            PlayerKeyAction.InstantSkip(1),
            PlayerKeys.handle(hidden(), PlayerKey.FastForward, isDown = true, repeatCount = 0)
        )
        assertEquals(
            PlayerKeyAction.Consume,
            PlayerKeys.handle(hidden(), PlayerKey.FastForward, isDown = true, repeatCount = 2)
        )
        assertEquals(
            PlayerKeyAction.NextChapterOrItem,
            PlayerKeys.handle(hidden(), PlayerKey.MediaNext, isDown = true, repeatCount = 0)
        )
        assertEquals(
            PlayerKeyAction.PreviousChapterOrRestart,
            PlayerKeys.handle(hidden(), PlayerKey.MediaPrevious, isDown = true, repeatCount = 0)
        )
        assertEquals(
            PlayerKeyAction.ShowControlsAudio,
            PlayerKeys.handle(hidden(), PlayerKey.Menu, isDown = true, repeatCount = 0)
        )
        assertEquals(
            PlayerKeyAction.ToggleInfo,
            PlayerKeys.handle(hidden(), PlayerKey.Info, isDown = true, repeatCount = 0)
        )
        assertEquals(
            PlayerKeyAction.OpenSubtitles,
            PlayerKeys.handle(hidden(), PlayerKey.Captions, isDown = true, repeatCount = 0)
        )
    }

    @Test
    fun controlsTimelineRowsAndPopoverTransitions() {
        val timelineScrub = PlayerKeyState(
            mode = OsdMode.Controls,
            focusZone = FocusZone.Timeline,
            hasSkipPrompt = false,
            isSkipPromptFocused = false,
            isTimelineScrubbing = true,
            isHoldingSeek = false,
            popover = null
        )
        assertEquals(
            PlayerKeyAction.TimelineTap(1),
            PlayerKeys.handle(timelineScrub, PlayerKey.Right, isDown = true, repeatCount = 0)
        )
        assertEquals(
            PlayerKeyAction.CommitTimelineScrub,
            PlayerKeys.handle(timelineScrub, PlayerKey.Center, isDown = true, repeatCount = 0)
        )
        assertEquals(
            PlayerKeyAction.Consume,
            PlayerKeys.handle(
                timelineScrub.copy(isTimelineScrubbing = false),
                PlayerKey.Center,
                isDown = true,
                repeatCount = 1
            )
        )
        assertEquals(
            PlayerKeyAction.CancelTimelineScrub,
            PlayerKeys.handle(timelineScrub, PlayerKey.Back, isDown = true, repeatCount = 0)
        )

        val transportState = timelineScrub.copy(
            focusZone = FocusZone.Transport,
            isTimelineScrubbing = false
        )
        assertEquals(
            PlayerKeyAction.ShowRows,
            PlayerKeys.handle(transportState, PlayerKey.Down, isDown = true, repeatCount = 0)
        )
        assertEquals(
            PlayerKeyAction.Consume,
            PlayerKeys.handle(transportState, PlayerKey.Down, isDown = true, repeatCount = 1)
        )

        val rowsState = timelineScrub.copy(
            mode = OsdMode.Rows,
            focusZone = FocusZone.Rows,
            isTimelineScrubbing = false
        )
        assertEquals(
            PlayerKeyAction.CloseRows,
            PlayerKeys.handle(rowsState, PlayerKey.Back, isDown = true, repeatCount = 0)
        )

        val popoverState = timelineScrub.copy(
            focusZone = FocusZone.Popover,
            popover = PopoverKind.Audio
        )
        assertEquals(
            PlayerKeyAction.SwitchPopover(1),
            PlayerKeys.handle(popoverState, PlayerKey.Right, isDown = true, repeatCount = 0)
        )
        assertEquals(
            PlayerKeyAction.ClosePopover,
            PlayerKeys.handle(popoverState, PlayerKey.Back, isDown = true, repeatCount = 0)
        )
    }

    @Test
    fun controlsWithSkipPromptFocusedAlwaysTriggersSkipInsteadOfTogglingPlayback() {
        // Reproduces moving Up from the timeline onto Skip Intro while Controls are open.
        val timelineFocusSkip = PlayerKeyState(
            mode = OsdMode.Controls,
            focusZone = FocusZone.Timeline,
            hasSkipPrompt = true,
            isSkipPromptFocused = true,
            isTimelineScrubbing = false,
            isHoldingSeek = false,
            popover = null
        )
        assertEquals(
            PlayerKeyAction.TriggerSkipMarker,
            PlayerKeys.handle(timelineFocusSkip, PlayerKey.Center, isDown = true, repeatCount = 0)
        )
        assertEquals(
            PlayerKeyAction.Consume,
            PlayerKeys.handle(timelineFocusSkip, PlayerKey.Center, isDown = true, repeatCount = 1)
        )
        assertEquals(
            PlayerKeyAction.Consume,
            PlayerKeys.handle(timelineFocusSkip, PlayerKey.Center, isDown = false, repeatCount = 0)
        )
        assertEquals(
            PlayerKeyAction.PassThrough,
            PlayerKeys.handle(timelineFocusSkip, PlayerKey.Down, isDown = true, repeatCount = 0)
        )

        val skipZone = timelineFocusSkip.copy(focusZone = FocusZone.SkipMarker)
        assertEquals(
            PlayerKeyAction.TriggerSkipMarker,
            PlayerKeys.handle(skipZone, PlayerKey.Center, isDown = true, repeatCount = 0)
        )
        assertEquals(
            PlayerKeyAction.PassThrough,
            PlayerKeys.handle(skipZone, PlayerKey.Left, isDown = true, repeatCount = 0)
        )
    }

    @Test
    fun controlsTimelineUpHidesLikePlexAndPinDownReturnsToTheInfoChip() {
        val timeline = PlayerKeyState(
            mode = OsdMode.Controls,
            focusZone = FocusZone.Timeline,
            hasSkipPrompt = false,
            isSkipPromptFocused = false,
            isTimelineScrubbing = false,
            isHoldingSeek = false,
            popover = null
        )
        assertEquals(
            PlayerKeyAction.HideControls,
            PlayerKeys.handle(timeline, PlayerKey.Up, isDown = true, repeatCount = 0)
        )
        assertEquals(
            PlayerKeyAction.Consume,
            PlayerKeys.handle(timeline, PlayerKey.Up, isDown = true, repeatCount = 2)
        )
        // Taps still waiting for their burst to end seek first, then the controls hide.
        assertEquals(
            PlayerKeyAction.CommitTimelineScrubAndHide,
            PlayerKeys.handle(
                timeline.copy(isTimelineScrubbing = true),
                PlayerKey.Up,
                isDown = true,
                repeatCount = 0
            )
        )
        // Skip Intro / Skip Credits sits above the timeline, so Up still moves focus to it.
        assertEquals(
            PlayerKeyAction.PassThrough,
            PlayerKeys.handle(
                timeline.copy(hasSkipPrompt = true),
                PlayerKey.Up,
                isDown = true,
                repeatCount = 0
            )
        )
        // On the Info panel's Pin button, Down passes through to its target, the Info chip,
        // instead of opening the rows; Back still hides the controls.
        val pin = timeline.copy(focusZone = FocusZone.InfoPanel)
        assertEquals(
            PlayerKeyAction.PassThrough,
            PlayerKeys.handle(pin, PlayerKey.Down, isDown = true, repeatCount = 0)
        )
        assertEquals(
            PlayerKeyAction.PassThrough,
            PlayerKeys.handle(pin, PlayerKey.Up, isDown = true, repeatCount = 0)
        )
        assertEquals(
            PlayerKeyAction.HideControls,
            PlayerKeys.handle(pin, PlayerKey.Back, isDown = true, repeatCount = 0)
        )
        // Up from the transport row still moves focus to the timeline.
        assertEquals(
            PlayerKeyAction.PassThrough,
            PlayerKeys.handle(
                timeline.copy(focusZone = FocusZone.Transport),
                PlayerKey.Up,
                isDown = true,
                repeatCount = 0
            )
        )
    }
}
