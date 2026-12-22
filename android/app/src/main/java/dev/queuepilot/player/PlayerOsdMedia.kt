package dev.queuepilot.player

import android.os.Handler
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.media3.exoplayer.ExoPlayer

/**
 * Scrub execution, BIF thumbnail decoding, chapter navigation, and artwork loading for
 * [PlayerOsdBridge]. Keeps each player file focused and under the 400-line ceiling.
 */
@androidx.media3.common.util.UnstableApi
internal class PlayerOsdMedia(
    private val host: MainActivity,
    private val player: ExoPlayer,
    private val state: PlayerOsdState,
    private val handler: Handler,
    private val isClosed: () -> Boolean,
    private val onScheduleHide: (Long?) -> Unit,
    private val onSyncSubtitleLift: () -> Unit,
    private val onClosePopover: () -> Unit
) {
    private val scrub = ScrubController(SystemClock::elapsedRealtime)
    val bif: BifFrames
    private val commitTimelineTask = Runnable { commitTimelineScrub() }

    // A skip button with the controls open has already sought, so its burst only coalesces taps
    // and shows the preview; it ends after the burst window. Left in place, the burst kept the
    // controls from ever auto-hiding, and a later commit sought back to its stale target.
    private val endSkipBurstTask = Runnable {
        resetScrub()
        onScheduleHide(null)
    }

    init {
        val entry = host.playingEntry
        val partId = entry?.facts()?.optString("partId").orEmpty()
        val indexes = entry?.facts()?.optString("indexes").orEmpty()
        val hasSd = indexes.split(",").any { it.trim() == "sd" }
        val origin = host.playingOrigin.ifEmpty { host.server() }
        bif = BifFrames(origin, host.playingToken, partId, hasSd, host.network) {
            if (state.isScrubbing) updatePreviewAt(state.scrubTargetMs)
        }
        bif.start()
        loadInheritedCastIfNeeded()
    }

    private fun bounds() = ScrubController.Bounds(
        durationMs = maxOf(0L, host.playerScreen.playingDuration()),
        floorMs = host.sectionFloor,
        endMs = host.sectionEnd
    )

    private fun stepMs(direction: Int): Long =
        if (direction < 0) state.skipBackSec * 1000L else state.skipForwardSec * 1000L

    fun performInstantSkip(direction: Int) {
        handler.removeCallbacks(endSkipBurstTask)
        // This press seeks now, so timeline taps it joins must not seek a second time.
        handler.removeCallbacks(commitTimelineTask)
        val step = stepMs(direction)
        val target = scrub.tap(direction, step, player.currentPosition, bounds())
        player.seekTo(target)
        val signed = direction * step
        Log.i(MainActivity.QUEUE_LOG, "Seek ${if (signed >= 0) "+" else ""}$signed ms -> $target")
        syncScrubState()
        val isMinimal = state.mode == OsdMode.Hidden || state.mode == OsdMode.SeekHud
        if (isMinimal) {
            state.mode = OsdMode.SeekHud
            updatePreviewAt(target)
            onScheduleHide(SEEK_HUD_HIDE_MS)
            onSyncSubtitleLift()
        } else {
            if (state.popover != null) onClosePopover()
            updatePreviewAt(target)
            state.isSkipBurst = true
            handler.postDelayed(endSkipBurstTask, ScrubController.BURST_WINDOW_MS)
            onScheduleHide(null)
        }
    }

    /** Seeks timeline taps still waiting for their burst to end; anything else is left alone. */
    fun commitPendingTimelineTaps() {
        if (handler.hasCallbacks(commitTimelineTask)) commitTimelineScrub()
    }

    fun performHoldScrub(direction: Int, isTimeline: Boolean, onCancelHide: () -> Unit) {
        handler.removeCallbacks(endSkipBurstTask)
        state.isSkipBurst = false
        val target = scrub.holdRepeat(direction, player.currentPosition, bounds())
        syncScrubState()
        if (!isTimeline && state.mode == OsdMode.Hidden) state.mode = OsdMode.SeekHud
        updatePreviewAt(target)
        onCancelHide()
        handler.removeCallbacks(commitTimelineTask)
    }

    fun commitHoldScrub() {
        val target = scrub.commit() ?: return
        player.seekTo(target)
        Log.i(MainActivity.QUEUE_LOG, "Seek scrub -> $target")
        syncScrubState()
        updatePreviewAt(target)
        onScheduleHide(SEEK_HUD_HIDE_MS)
    }

    fun performTimelineTap(direction: Int) {
        handler.removeCallbacks(endSkipBurstTask)
        state.isSkipBurst = false
        val target = scrub.tap(direction, stepMs(direction), player.currentPosition, bounds())
        syncScrubState()
        updatePreviewAt(target)
        handler.removeCallbacks(commitTimelineTask)
        handler.postDelayed(commitTimelineTask, ScrubController.BURST_WINDOW_MS)
        onScheduleHide(null)
    }

    fun commitTimelineScrub() {
        handler.removeCallbacks(commitTimelineTask)
        val target = scrub.commit() ?: return
        player.seekTo(target)
        Log.i(MainActivity.QUEUE_LOG, "Seek timeline -> $target")
        scrub.reset()
        syncScrubState()
        state.positionMs = target
        onScheduleHide(null)
    }

    fun cancelTimelineScrub() {
        handler.removeCallbacks(commitTimelineTask)
        scrub.cancel()
        syncScrubState()
        onScheduleHide(null)
    }

    fun resetScrub() {
        handler.removeCallbacks(commitTimelineTask)
        handler.removeCallbacks(endSkipBurstTask)
        scrub.reset()
        syncScrubState()
    }

    private fun syncScrubState() {
        val snap = scrub.snapshot()
        state.isScrubbing = snap.isScrubbing
        if (!snap.isScrubbing) state.isSkipBurst = false
        state.isHoldingSeek = snap.isHolding
        state.scrubTargetMs = snap.targetMs
        state.scrubSpeedLabel = snap.speedLabel
        if (!snap.isScrubbing) {
            state.previewBitmap = null
            state.previewFrameLabel = ""
        }
    }

    fun updatePreviewAt(positionMs: Long) {
        if (!bif.isReady()) {
            state.previewBitmap = null
            state.previewFrameLabel = ""
            return
        }
        val frameIdx = bif.frameNumberAt(positionMs)
        state.previewFrameLabel =
            if (frameIdx >= 0) "frame ${frameIdx + 1} of ${bif.frameCount()}" else ""
        val cached = bif.frameAt(positionMs) { decodedFrame, bitmap ->
            if ((state.isScrubbing || state.mode == OsdMode.SeekHud) &&
                bif.frameNumberAt(state.scrubTargetMs) == decodedFrame
            ) {
                state.previewBitmap = bitmap
            }
        }
        if (cached != null) state.previewBitmap = cached
    }

    fun jumpChapter(direction: Int, onNextQueueItem: () -> Unit) {
        val chapters = host.playbackMenus.playingChapters()
        if (chapters.isEmpty()) {
            if (direction > 0 && state.hasNextQueueItem) {
                onNextQueueItem()
            } else if (direction < 0) {
                player.seekTo(maxOf(0L, host.sectionFloor))
            }
            return
        }
        val pos = player.currentPosition
        val current = Chapters.current(chapters, pos)
        val targetMs =
            if (direction > 0) {
                val next = chapters.getOrNull(current + 1)
                if (next == null) {
                    if (state.hasNextQueueItem) onNextQueueItem()
                    return
                }
                Chapters.seekTarget(next.startMs(), host.sectionFloor, host.sectionEnd)
            } else {
                val cur = chapters.getOrNull(current)
                if (cur != null && pos - cur.startMs() > 3_000L) {
                    Chapters.seekTarget(cur.startMs(), host.sectionFloor, host.sectionEnd)
                } else {
                    val prev = chapters.getOrNull(maxOf(0, current - 1)) ?: chapters.first()
                    Chapters.seekTarget(prev.startMs(), host.sectionFloor, host.sectionEnd)
                }
            }
        player.seekTo(targetMs)
        state.positionMs = targetMs
    }

    fun loadArtwork(thumb: String, widthPx: Int, heightPx: Int, done: (ImageBitmap) -> Unit) {
        val origin = host.playingOrigin.ifEmpty { host.server() }
        val secret = host.playingToken.ifEmpty { host.token() }
        val request = host.generation
        host.network.execute {
            try {
                val bmp = host.artwork(origin, secret, thumb, maxOf(widthPx, heightPx))
                if (bmp != null) {
                    val img = bmp.asImageBitmap()
                    host.runOnUiThread { if (!isClosed() && request == host.generation) done(img) }
                }
            } catch (_: Exception) {
            }
        }
    }

    fun loadCastPhoto(thumb: String, done: (ImageBitmap) -> Unit) {
        val origin = host.playingOrigin.ifEmpty { host.server() }
        val secret = host.playingToken.ifEmpty { host.token() }
        val request = host.generation
        val isExternal = TitleCast.isExternalPhoto(thumb)
        host.network.execute {
            var bmp = try {
                host.artwork(origin, secret, thumb, 200)
            } catch (_: Exception) {
                null
            }
            if (bmp == null && isExternal) {
                bmp = try {
                    MainActivity.portrait(AvatarImage.get(thumb))
                } catch (_: Exception) {
                    null
                }
            }
            if (bmp != null) {
                val img = bmp.asImageBitmap()
                host.runOnUiThread { if (!isClosed() && request == host.generation) done(img) }
            }
        }
    }

    fun loadChapterBif(startMs: Long, done: (ImageBitmap) -> Unit) {
        val cached = bif.frameAt(startMs) { _, img -> done(img) }
        if (cached != null) done(cached)
    }

    fun nextQueueItem() {
        if (host.advancing || host.nativePlan == null) return
        host.playbackReports.reportPlayback("skip")
        host.advancing = true
        host.nativeIndex++
        host.nativeQueuePlayback.loadNativeItem()
    }

    fun openFullQueue() {
        host.nativeQueue?.let { host.nativeQueuePlayback.leaveForFullQueue(it) }
    }

    fun infoPinKey() = "player-info-pinned-${host.activeId.ifEmpty { "default" }}"

    fun toggleInfo(onSync: () -> Unit) {
        state.isInfoVisible = !state.isInfoVisible
        if (!state.isInfoVisible && state.isInfoPinned) {
            state.isInfoPinned = false
            host.prefs().edit().putBoolean(infoPinKey(), false).apply()
        }
        onSync()
        onScheduleHide(null)
    }

    fun togglePinInfo(onSync: () -> Unit) {
        state.isInfoPinned = !state.isInfoPinned
        if (state.isInfoPinned) state.isInfoVisible = true
        host.prefs().edit().putBoolean(infoPinKey(), state.isInfoPinned).apply()
        onSync()
        onScheduleHide(null)
    }

    /** After an error the player still means to play, but only [play] starts it again. */
    fun isMeantToPlay() = player.playWhenReady && player.playerError == null

    /** Plays; after an error, tries again from the same place. */
    fun play() {
        if (player.playerError != null) {
            host.conversionPlayback.beforeTryingAgain()
            player.prepare()
        }
        player.play()
    }

    fun seekToTarget(positionMs: Long): Long {
        val target = Chapters.seekTarget(positionMs, host.sectionFloor, host.sectionEnd)
        player.seekTo(target)
        state.positionMs = target
        return target
    }

    fun shouldAutoHide(isErrorShowing: Boolean): Boolean {
        val pbState = player.playbackState
        if (state.mode == OsdMode.Hidden ||
            isErrorShowing ||
            !host.panels.isEmpty() ||
            pbState == androidx.media3.common.Player.STATE_IDLE ||
            pbState == androidx.media3.common.Player.STATE_ENDED
        ) {
            return false
        }
        return state.mode == OsdMode.SeekHud ||
            (state.isPlaying && state.popover == null && !state.isScrubbing)
    }

    fun syncSubtitleLift() {
        val lift = if (state.mode == OsdMode.Controls ||
            state.mode == OsdMode.Rows
        ) {
            0.28f
        } else {
            0.08f
        }
        host.playerView?.subtitleView?.setBottomPaddingFraction(lift)
    }

    fun refreshPopover(kind: PopoverKind) {
        state.popoverTitle = PlayerOsdData.popoverTitle(kind)
        state.popoverChoices = PlayerOsdData.popoverChoices(host, kind)
    }

    fun close() {
        handler.removeCallbacks(commitTimelineTask)
        bif.close()
    }

    private fun loadInheritedCastIfNeeded() {
        val entry = host.playingEntry ?: return
        if (TitleCast.inheritedKeys(
                entry.type(),
                entry.seasonKey(),
                entry.showKey()
            ).isEmpty()
        ) {
            return
        }
        val origin = host.playingOrigin
        val secret = host.playingToken
        val request = host.generation
        host.network.execute {
            val complete = host.castPanel.withInheritedCast(entry, origin, secret)
            host.runOnUiThread {
                if (isClosed() || request != host.generation ||
                    host.playingEntry != entry
                ) {
                    return@runOnUiThread
                }
                host.playingEntry = complete
                state.cast = PlayerOsdData.buildCast(complete)
            }
        }
    }

    companion object {
        private const val SEEK_HUD_HIDE_MS = 3_500L
    }
}
