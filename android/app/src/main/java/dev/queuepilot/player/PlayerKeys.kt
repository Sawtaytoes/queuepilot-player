package dev.queuepilot.player

/** Visibility modes of the Plex-style player OSD. */
internal enum class OsdMode {
    Hidden,
    SeekHud,
    Controls,
    Rows
}

/** Which bottom zone owns focus while the controls or rows are visible. */
internal enum class FocusZone {
    Timeline,
    Transport,
    Rows,
    Popover,
    SkipMarker,

    /** The Info panel's Pin button; every key but Back passes through to Compose focus. */
    InfoPanel
}

/** Right-side format chips that can open a non-center-blocking popover. */
internal enum class PopoverKind {
    Video,
    Audio,
    Subtitles,
    Speed
}

/** Key categories understood by the pure player key state machine (no Android KeyEvent dependency). */
internal enum class PlayerKey {
    Left,
    Right,
    Up,
    Down,
    Center,
    Back,
    PlayPause,
    Play,
    Pause,
    FastForward,
    Rewind,
    MediaNext,
    MediaPrevious,
    Menu,
    Info,
    Captions,
    Other
}

/** Pure input snapshot for [PlayerKeys.handle]. */
internal data class PlayerKeyState(
    val mode: OsdMode,
    val focusZone: FocusZone,
    val hasSkipPrompt: Boolean,
    val isSkipPromptFocused: Boolean,
    val isTimelineScrubbing: Boolean,
    val isHoldingSeek: Boolean,
    val popover: PopoverKind?
)

/** Semantic outcome of a remote key event. */
internal sealed interface PlayerKeyAction {
    /** Do not consume the key; let Compose/Android handle focus navigation normally. */
    data object PassThrough : PlayerKeyAction

    /** Consume the event with no side effect (for example, matching ACTION_UP or ignored repeat). */
    data object Consume : PlayerKeyAction

    data class InstantSkip(val direction: Int) : PlayerKeyAction
    data class HoldScrub(val direction: Int) : PlayerKeyAction
    data object CommitHoldScrub : PlayerKeyAction

    data class TimelineTap(val direction: Int) : PlayerKeyAction
    data class TimelineHold(val direction: Int) : PlayerKeyAction
    data object CommitTimelineScrub : PlayerKeyAction
    data object CancelTimelineScrub : PlayerKeyAction
    data object CommitTimelineScrubAndHide : PlayerKeyAction

    data object ShowControlsPlayPause : PlayerKeyAction
    data object ShowControlsTimeline : PlayerKeyAction
    data object ShowControlsAudio : PlayerKeyAction
    data object ShowRows : PlayerKeyAction
    data object CloseRows : PlayerKeyAction
    data object HideControls : PlayerKeyAction

    data object TriggerSkipMarker : PlayerKeyAction
    data object DismissSkipMarker : PlayerKeyAction
    data object ExitPlayer : PlayerKeyAction

    data object TogglePlayPause : PlayerKeyAction
    data object PlayOnly : PlayerKeyAction
    data object PauseOnly : PlayerKeyAction

    data object NextChapterOrItem : PlayerKeyAction
    data object PreviousChapterOrRestart : PlayerKeyAction

    data object ToggleInfo : PlayerKeyAction
    data object OpenSubtitles : PlayerKeyAction
    data class SwitchPopover(val direction: Int) : PlayerKeyAction
    data object ClosePopover : PlayerKeyAction
}

/**
 * Pure key routing table matching the Plex-style player design.
 *
 * Every handled key consumes both its DOWN and UP events. Focus movement inside the transport row,
 * rows, and popover lists returns [PlayerKeyAction.PassThrough] so Compose TV focus search handles
 * them natively while Back, media keys, and hidden-mode D-pad keys are intercepted deterministically.
 */
internal object PlayerKeys {
    fun handle(
        state: PlayerKeyState,
        key: PlayerKey,
        isDown: Boolean,
        repeatCount: Int
    ): PlayerKeyAction {
        if (!isDown) return handleUp(state, key)
        // Global transport & hardware shortcut keys work in every mode.
        val globalAction =
            when (key) {
                PlayerKey.PlayPause -> PlayerKeyAction.TogglePlayPause
                PlayerKey.Play -> PlayerKeyAction.PlayOnly
                PlayerKey.Pause -> PlayerKeyAction.PauseOnly
                PlayerKey.FastForward -> PlayerKeyAction.InstantSkip(1)
                PlayerKey.Rewind -> PlayerKeyAction.InstantSkip(-1)
                PlayerKey.MediaNext -> PlayerKeyAction.NextChapterOrItem
                PlayerKey.MediaPrevious -> PlayerKeyAction.PreviousChapterOrRestart
                PlayerKey.Info -> PlayerKeyAction.ToggleInfo
                PlayerKey.Captions -> PlayerKeyAction.OpenSubtitles
                PlayerKey.Menu -> PlayerKeyAction.ShowControlsAudio
                else -> null
            }
        if (globalAction != null) {
            return if (repeatCount == 0) globalAction else PlayerKeyAction.Consume
        }
        if (state.popover != null) return handlePopover(key, repeatCount)
        return when (state.mode) {
            OsdMode.Hidden, OsdMode.SeekHud -> handleHidden(state, key, repeatCount)
            OsdMode.Controls -> handleControls(state, key, repeatCount)
            OsdMode.Rows -> handleRows(state, key, repeatCount)
        }
    }

    private fun handleUp(state: PlayerKeyState, key: PlayerKey): PlayerKeyAction {
        if (key == PlayerKey.Left || key == PlayerKey.Right) {
            if (state.isHoldingSeek) {
                return if (state.mode == OsdMode.Controls &&
                    state.focusZone == FocusZone.Timeline
                ) {
                    PlayerKeyAction.CommitTimelineScrub
                } else {
                    PlayerKeyAction.CommitHoldScrub
                }
            }
            if (state.mode == OsdMode.Hidden || state.mode == OsdMode.SeekHud) {
                return PlayerKeyAction.Consume
            }
            if (state.mode == OsdMode.Controls && state.focusZone == FocusZone.Timeline) {
                return PlayerKeyAction.Consume
            }
        }
        return when (key) {
            PlayerKey.PlayPause,
            PlayerKey.Play,
            PlayerKey.Pause,
            PlayerKey.FastForward,
            PlayerKey.Rewind,
            PlayerKey.MediaNext,
            PlayerKey.MediaPrevious,
            PlayerKey.Menu,
            PlayerKey.Info,
            PlayerKey.Captions -> PlayerKeyAction.Consume

            PlayerKey.Back -> PlayerKeyAction.Consume

            PlayerKey.Up, PlayerKey.Down, PlayerKey.Center ->
                if (state.mode == OsdMode.Hidden || state.mode == OsdMode.SeekHud) {
                    PlayerKeyAction.Consume
                } else if (key == PlayerKey.Center &&
                    (state.isSkipPromptFocused || state.focusZone == FocusZone.SkipMarker)
                ) {
                    PlayerKeyAction.Consume
                } else {
                    PlayerKeyAction.PassThrough
                }

            else -> PlayerKeyAction.PassThrough
        }
    }

    private fun handleHidden(
        state: PlayerKeyState,
        key: PlayerKey,
        repeatCount: Int
    ): PlayerKeyAction = when (key) {
        PlayerKey.Left -> if (repeatCount ==
            0
        ) {
            PlayerKeyAction.InstantSkip(-1)
        } else {
            PlayerKeyAction.HoldScrub(-1)
        }

        PlayerKey.Right -> if (repeatCount ==
            0
        ) {
            PlayerKeyAction.InstantSkip(1)
        } else {
            PlayerKeyAction.HoldScrub(1)
        }

        PlayerKey.Up -> if (repeatCount ==
            0
        ) {
            PlayerKeyAction.ShowControlsTimeline
        } else {
            PlayerKeyAction.Consume
        }

        PlayerKey.Down -> if (repeatCount ==
            0
        ) {
            PlayerKeyAction.ShowRows
        } else {
            PlayerKeyAction.Consume
        }

        PlayerKey.Center ->
            if (repeatCount > 0) {
                PlayerKeyAction.Consume
            } else if (state.hasSkipPrompt) {
                PlayerKeyAction.TriggerSkipMarker
            } else {
                PlayerKeyAction.ShowControlsPlayPause
            }

        PlayerKey.Back ->
            if (repeatCount > 0) {
                PlayerKeyAction.Consume
            } else if (state.hasSkipPrompt) {
                PlayerKeyAction.DismissSkipMarker
            } else if (state.mode == OsdMode.SeekHud) {
                PlayerKeyAction.HideControls
            } else {
                PlayerKeyAction.ExitPlayer
            }

        else -> PlayerKeyAction.PassThrough
    }

    private fun handleControls(
        state: PlayerKeyState,
        key: PlayerKey,
        repeatCount: Int
    ): PlayerKeyAction {
        if (key == PlayerKey.Back) {
            if (repeatCount > 0) return PlayerKeyAction.Consume
            return if (state.focusZone == FocusZone.Timeline && state.isTimelineScrubbing) {
                PlayerKeyAction.CancelTimelineScrub
            } else {
                PlayerKeyAction.HideControls
            }
        }
        if (state.isSkipPromptFocused || state.focusZone == FocusZone.SkipMarker) {
            return if (key == PlayerKey.Center) {
                if (repeatCount == 0) PlayerKeyAction.TriggerSkipMarker else PlayerKeyAction.Consume
            } else {
                PlayerKeyAction.PassThrough
            }
        }
        if (state.focusZone == FocusZone.Timeline) {
            return when (key) {
                PlayerKey.Left -> if (repeatCount ==
                    0
                ) {
                    PlayerKeyAction.TimelineTap(-1)
                } else {
                    PlayerKeyAction.TimelineHold(-1)
                }

                PlayerKey.Right -> if (repeatCount ==
                    0
                ) {
                    PlayerKeyAction.TimelineTap(1)
                } else {
                    PlayerKeyAction.TimelineHold(1)
                }

                PlayerKey.Center ->
                    if (repeatCount > 0) {
                        PlayerKeyAction.Consume
                    } else if (state.isTimelineScrubbing) {
                        PlayerKeyAction.CommitTimelineScrub
                    } else {
                        PlayerKeyAction.TogglePlayPause
                    }

                // Plex: Up from the timeline hides the controls. Taps still waiting for their
                // burst to end seek first, so a quick Right, Right, Up keeps the skip. A Skip
                // Intro / Skip Credits button sits above the timeline, so Up still reaches it.
                PlayerKey.Up ->
                    when {
                        repeatCount > 0 -> PlayerKeyAction.Consume
                        state.isTimelineScrubbing -> PlayerKeyAction.CommitTimelineScrubAndHide
                        state.hasSkipPrompt -> PlayerKeyAction.PassThrough
                        else -> PlayerKeyAction.HideControls
                    }

                else -> PlayerKeyAction.PassThrough
            }
        }
        if (state.focusZone == FocusZone.Transport && key == PlayerKey.Down) {
            return if (repeatCount == 0) PlayerKeyAction.ShowRows else PlayerKeyAction.Consume
        }
        return PlayerKeyAction.PassThrough
    }

    private fun handleRows(
        state: PlayerKeyState,
        key: PlayerKey,
        repeatCount: Int
    ): PlayerKeyAction = when {
        key == PlayerKey.Back -> if (repeatCount == 0) {
            PlayerKeyAction.CloseRows
        } else {
            PlayerKeyAction.Consume
        }

        key == PlayerKey.Center &&
            (state.isSkipPromptFocused || state.focusZone == FocusZone.SkipMarker) ->
            if (repeatCount == 0) PlayerKeyAction.TriggerSkipMarker else PlayerKeyAction.Consume

        else -> PlayerKeyAction.PassThrough
    }

    private fun handlePopover(key: PlayerKey, repeatCount: Int): PlayerKeyAction = when (key) {
        PlayerKey.Back -> if (repeatCount ==
            0
        ) {
            PlayerKeyAction.ClosePopover
        } else {
            PlayerKeyAction.Consume
        }

        PlayerKey.Left -> if (repeatCount ==
            0
        ) {
            PlayerKeyAction.SwitchPopover(-1)
        } else {
            PlayerKeyAction.Consume
        }

        PlayerKey.Right -> if (repeatCount ==
            0
        ) {
            PlayerKeyAction.SwitchPopover(1)
        } else {
            PlayerKeyAction.Consume
        }

        else -> PlayerKeyAction.PassThrough
    }
}
