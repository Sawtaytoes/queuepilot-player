package dev.queuepilot.player

import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.widget.FrameLayout
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.media3.exoplayer.ExoPlayer

/**
 * Java-facing bridge for the Compose Plex-style player OSD. Installs the [ComposeView] over
 * [PlayerView], routes remote keys through [PlayerKeys], manages auto-hide timers, subtitle
 * vertical lift, and [PlaybackStats] sampling.
 */
@androidx.media3.common.util.UnstableApi
internal class PlayerOsdBridge private constructor(
    private val host: MainActivity,
    private val player: ExoPlayer,
    private val stats: PlaybackStats,
    private val isDebugStatsActive: Boolean
) : PlayerOsdCallbacks {
    val state = PlayerOsdState()
    private val handler = Handler(Looper.getMainLooper())
    private var isClosed = false
    private var isStatsRunning = false
    private val autoHideTask = Runnable { hideAll() }
    private val media = PlayerOsdMedia(
        host = host,
        player = player,
        state = state,
        handler = handler,
        isClosed = { isClosed },
        onScheduleHide = { delay -> scheduleAutoHide(delay) },
        onSyncSubtitleLift = ::syncSubtitleLift
    )

    init {
        PlayerOsdData.initMetadata(state, host)
        state.isInfoPinned = host.prefs().getBoolean(infoPinKey(), false)
        state.isInfoVisible = state.isInfoPinned
        if (isDebugStatsActive) stats.setSecondaryListener(::onStatsSample)
        refreshPosition()
        syncStatsSampling()
    }

    fun onKey(event: KeyEvent): Boolean {
        if (isClosed) return false
        if (event.action != KeyEvent.ACTION_DOWN && event.action != KeyEvent.ACTION_UP) return false
        val mapped = PlayerOsdData.mapKey(event.keyCode)
        val isDown = event.action == KeyEvent.ACTION_DOWN
        val action = PlayerKeys.handle(state.keyState(), mapped, isDown, event.repeatCount)
        if (action == PlayerKeyAction.PassThrough) {
            if (isDown && state.mode != OsdMode.Hidden) scheduleAutoHide()
            return false
        }
        executeAction(action)
        return true
    }

    fun refreshPosition() {
        if (isClosed) return
        PlayerOsdData.refreshTimelineState(state, host, player)
        if (!state.isPlaying && state.mode == OsdMode.Controls) {
            handler.removeCallbacks(autoHideTask)
        }
    }

    fun onTracksOrVideoChanged() {
        if (isClosed) return
        PlayerOsdData.updateFormatChips(state, host, player, stats)
        state.popover?.let { refreshPopover(it) }
    }

    fun setStatusText(text: String) {
        if (!isClosed) state.statusText = text
    }

    fun showErrorControls() {
        if (!isClosed) showControls(ControlFocusTarget.PlayPause)
    }

    fun setSkipMarker(label: String?, pullFocus: Boolean) {
        if (isClosed) return
        state.skipMarkerLabel = label
        if (label == null) {
            state.isSkipPromptFocused = false
        } else if (pullFocus && state.mode == OsdMode.Hidden) {
            state.requestControlFocus(ControlFocusTarget.SkipMarker)
        }
    }

    fun onPlaybackPausedChanged(isPlaying: Boolean) {
        if (isClosed) return
        state.isPlaying = isPlaying
        if (!isPlaying && state.mode == OsdMode.Hidden) {
            showControls(ControlFocusTarget.PlayPause)
        } else {
            scheduleAutoHide()
        }
    }

    fun close() {
        if (isClosed) return
        isClosed = true
        handler.removeCallbacksAndMessages(null)
        media.close()
        stats.setSecondaryListener(null)
        if (!isDebugStatsActive) {
            if (isStatsRunning) {
                stats.stop()
                isStatsRunning = false
            }
            stats.release()
        }
    }

    private fun onStatsSample(s: PlaybackStats) {
        if (isClosed) return
        state.stats = PlayerOsdData.snapshotStats(s, state.isConverted)
        PlayerOsdData.updateFormatChips(state, host, player, s)
    }

    private fun executeAction(action: PlayerKeyAction) {
        when (action) {
            PlayerKeyAction.Consume, PlayerKeyAction.PassThrough -> Unit

            is PlayerKeyAction.InstantSkip -> media.performInstantSkip(action.direction)

            is PlayerKeyAction.HoldScrub ->
                media.performHoldScrub(action.direction, isTimeline = false) {
                    handler.removeCallbacks(autoHideTask)
                }

            PlayerKeyAction.CommitHoldScrub -> media.commitHoldScrub()

            is PlayerKeyAction.TimelineTap -> media.performTimelineTap(action.direction)

            is PlayerKeyAction.TimelineHold ->
                media.performHoldScrub(action.direction, isTimeline = true) {
                    handler.removeCallbacks(autoHideTask)
                }

            PlayerKeyAction.CommitTimelineScrub -> media.commitTimelineScrub()

            PlayerKeyAction.CancelTimelineScrub -> media.cancelTimelineScrub()

            PlayerKeyAction.ShowControlsPlayPause -> showControls(ControlFocusTarget.PlayPause)

            PlayerKeyAction.ShowControlsTimeline -> showControls(ControlFocusTarget.Timeline)

            PlayerKeyAction.ShowControlsAudio -> showControls(ControlFocusTarget.AudioChip)

            PlayerKeyAction.ShowRows -> openRows()

            PlayerKeyAction.CloseRows -> onCloseRows()

            PlayerKeyAction.HideControls -> hideAll()

            PlayerKeyAction.TriggerSkipMarker -> host.playerControls.skipMarker()

            PlayerKeyAction.DismissSkipMarker -> host.playerControls.dismissSkip()

            PlayerKeyAction.ExitPlayer -> host.back()

            PlayerKeyAction.TogglePlayPause -> onTogglePlayPause()

            PlayerKeyAction.PlayOnly -> {
                player.play()
                onPlaybackPausedChanged(true)
            }

            PlayerKeyAction.PauseOnly -> {
                player.pause()
                onPlaybackPausedChanged(false)
            }

            PlayerKeyAction.NextChapterOrItem -> media.jumpChapter(1, ::onNextQueueItem)

            PlayerKeyAction.PreviousChapterOrRestart -> media.jumpChapter(-1, ::onNextQueueItem)

            PlayerKeyAction.ToggleInfo -> onToggleInfo()

            PlayerKeyAction.OpenSubtitles -> {
                showControls(ControlFocusTarget.SubtitlesChip)
                onOpenPopover(PopoverKind.Subtitles)
            }

            is PlayerKeyAction.SwitchPopover -> switchPopover(action.direction)

            PlayerKeyAction.ClosePopover -> closePopover()
        }
    }

    private fun showControls(focus: ControlFocusTarget) {
        media.resetScrub()
        state.popover = null
        state.mode = OsdMode.Controls
        state.focusZone =
            if (focus == ControlFocusTarget.Timeline) FocusZone.Timeline else FocusZone.Transport
        if (focus != ControlFocusTarget.Timeline && focus != ControlFocusTarget.SkipMarker) {
            state.lastTransportTarget = focus
        }
        state.requestControlFocus(focus)
        PlayerOsdData.updateFormatChips(state, host, player, stats)
        refreshPosition()
        syncStatsSampling()
        syncSubtitleLift()
        host.playerControls.onOsdVisibilityChanged(true)
        scheduleAutoHide()
    }

    private fun openRows() {
        if (!state.hasRows) {
            showControls(ControlFocusTarget.PlayPause)
            return
        }
        media.resetScrub()
        state.popover = null
        state.mode = OsdMode.Rows
        state.focusZone = FocusZone.Rows
        refreshPosition()
        syncStatsSampling()
        syncSubtitleLift()
        host.playerControls.onOsdVisibilityChanged(true)
        scheduleAutoHide(ROWS_HIDE_MS)
    }

    private fun hideAll() {
        handler.removeCallbacks(autoHideTask)
        media.resetScrub()
        state.popover = null
        state.mode = OsdMode.Hidden
        state.focusZone = FocusZone.Transport
        if (!state.isInfoPinned) state.isInfoVisible = false
        syncStatsSampling()
        syncSubtitleLift()
        host.playerControls.onOsdVisibilityChanged(false)
    }

    private fun scheduleAutoHide(delayMs: Long? = null) {
        handler.removeCallbacks(autoHideTask)
        if (state.mode == OsdMode.Hidden) return
        if (state.mode != OsdMode.SeekHud &&
            (!state.isPlaying || state.popover != null || state.isScrubbing)
        ) {
            return
        }
        handler.postDelayed(
            autoHideTask,
            delayMs ?: if (state.mode == OsdMode.Rows) ROWS_HIDE_MS else CONTROLS_HIDE_MS
        )
    }

    private fun syncSubtitleLift() {
        val subtitleView = host.playerView?.subtitleView ?: return
        subtitleView.setBottomPaddingFraction(
            if (state.mode == OsdMode.Controls || state.mode == OsdMode.Rows) 0.28f else 0.08f
        )
    }

    private fun syncStatsSampling() {
        if (isDebugStatsActive) return
        val isOpen = state.mode == OsdMode.Controls || state.mode == OsdMode.Rows
        val shouldRun = isOpen || state.isInfoVisible || state.isInfoPinned
        if (shouldRun == isStatsRunning) return
        isStatsRunning = shouldRun
        if (shouldRun) stats.start(::onStatsSample) else stats.stop()
    }

    private fun refreshPopover(kind: PopoverKind) {
        state.popoverTitle = PlayerOsdData.popoverTitle(kind)
        state.popoverChoices = PlayerOsdData.popoverChoices(host, kind)
    }

    private fun switchPopover(direction: Int) {
        val current = state.popover ?: return
        val kinds = PopoverKind.entries
        onOpenPopover(kinds[(current.ordinal + direction + kinds.size) % kinds.size])
    }

    private fun closePopover() {
        val kind = state.popover ?: return
        state.popover = null
        state.focusZone = FocusZone.Transport
        state.requestControlFocus(PlayerOsdData.chipForPopover(kind))
        scheduleAutoHide()
    }

    private fun infoPinKey() = "player-info-pinned-${host.activeId.ifEmpty { "default" }}"

    override fun onTogglePlayPause() {
        if (player.playWhenReady) player.pause() else player.play()
        onPlaybackPausedChanged(player.playWhenReady)
    }

    override fun onSkipBack() = media.performInstantSkip(-1)
    override fun onSkipForward() = media.performInstantSkip(1)
    override fun onBackToTitle() = host.back()
    override fun onSkipMarker() = host.playerControls.skipMarker()
    override fun onOpenRows() = openRows()
    override fun onCloseRows() = showControls(state.lastTransportTarget)
    override fun onUserActivity() = scheduleAutoHide()
    override fun onSelectCast(person: PlayerCastItem) = host.castPanel.showCast(host.playingEntry)
    override fun formatClock(ms: Long) = PlayerOsdData.formatClock(ms)
    override fun onLoadArtwork(
        thumb: String,
        widthPx: Int,
        heightPx: Int,
        done: (ImageBitmap) -> Unit
    ) = media.loadArtwork(thumb, widthPx, heightPx, done)
    override fun onLoadCastPhoto(thumb: String, done: (ImageBitmap) -> Unit) =
        media.loadCastPhoto(thumb, done)
    override fun onLoadChapterBif(startMs: Long, done: (ImageBitmap) -> Unit) =
        media.loadChapterBif(startMs, done)

    override fun onNextQueueItem() = media.nextQueueItem()
    override fun onOpenFullQueue() = media.openFullQueue()

    override fun onOpenPopover(kind: PopoverKind) {
        if (state.popover == kind) {
            closePopover()
            return
        }
        state.popover = kind
        state.focusZone = FocusZone.Popover
        refreshPopover(kind)
        handler.removeCallbacks(autoHideTask)
    }

    override fun onSelectPopoverChoice(kind: PopoverKind, index: Int) {
        PlayerOsdData.selectPopoverChoice(host, kind, index)
        PlayerOsdData.updateFormatChips(state, host, player, stats)
        closePopover()
    }

    override fun onToggleInfo() {
        state.isInfoVisible = !state.isInfoVisible
        if (!state.isInfoVisible && state.isInfoPinned) {
            state.isInfoPinned = false
            host.prefs().edit().putBoolean(infoPinKey(), false).apply()
        }
        syncStatsSampling()
        scheduleAutoHide()
    }

    override fun onTogglePinInfo() {
        state.isInfoPinned = !state.isInfoPinned
        if (state.isInfoPinned) state.isInfoVisible = true
        host.prefs().edit().putBoolean(infoPinKey(), state.isInfoPinned).apply()
        syncStatsSampling()
        scheduleAutoHide()
    }

    override fun onSelectChapter(startMs: Long) {
        val target = Chapters.seekTarget(startMs, host.sectionFloor, host.sectionEnd)
        player.seekTo(target)
        state.positionMs = target
        showControls(ControlFocusTarget.PlayPause)
        scheduleAutoHide(2_000L)
    }

    override fun onSeekTo(positionMs: Long) {
        val target = Chapters.seekTarget(positionMs, host.sectionFloor, host.sectionEnd)
        player.seekTo(target)
        state.positionMs = target
        scheduleAutoHide()
    }

    companion object {
        private const val CONTROLS_HIDE_MS = 5_000L
        private const val ROWS_HIDE_MS = 10_000L

        @JvmStatic
        fun install(
            host: MainActivity,
            root: FrameLayout,
            player: ExoPlayer,
            stats: PlaybackStats,
            isDebugStatsActive: Boolean
        ): PlayerOsdBridge {
            val bridge = PlayerOsdBridge(host, player, stats, isDebugStatsActive)
            val view = ComposeView(host).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                setContent {
                    QueuePilotTvTheme(host.ui.scale) {
                        PlayerOsd(state = bridge.state, callbacks = bridge)
                    }
                }
            }
            root.addView(view, FrameLayout.LayoutParams(-1, -1))
            return bridge
        }
    }
}
