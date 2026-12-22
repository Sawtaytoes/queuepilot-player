package dev.queuepilot.player

import android.os.SystemClock
import android.view.KeyEvent
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import java.text.DateFormat
import java.util.Date

/**
 * Pure data builders and key-mapping helpers used by [PlayerOsdBridge] to keep each file small and
 * readable.
 */
@androidx.media3.common.util.UnstableApi
internal object PlayerOsdData {
    fun mapKey(keyCode: Int): PlayerKey = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_LEFT -> PlayerKey.Left

        KeyEvent.KEYCODE_DPAD_RIGHT -> PlayerKey.Right

        KeyEvent.KEYCODE_DPAD_UP -> PlayerKey.Up

        KeyEvent.KEYCODE_DPAD_DOWN -> PlayerKey.Down

        KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_NUMPAD_ENTER,
        KeyEvent.KEYCODE_BUTTON_A -> PlayerKey.Center

        KeyEvent.KEYCODE_BACK,
        KeyEvent.KEYCODE_BUTTON_B -> PlayerKey.Back

        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> PlayerKey.PlayPause

        KeyEvent.KEYCODE_MEDIA_PLAY -> PlayerKey.Play

        KeyEvent.KEYCODE_MEDIA_PAUSE -> PlayerKey.Pause

        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> PlayerKey.FastForward

        KeyEvent.KEYCODE_MEDIA_REWIND -> PlayerKey.Rewind

        KeyEvent.KEYCODE_MEDIA_NEXT,
        KeyEvent.KEYCODE_BUTTON_R1 -> PlayerKey.MediaNext

        KeyEvent.KEYCODE_MEDIA_PREVIOUS,
        KeyEvent.KEYCODE_BUTTON_L1 -> PlayerKey.MediaPrevious

        KeyEvent.KEYCODE_MENU -> PlayerKey.Menu

        KeyEvent.KEYCODE_INFO -> PlayerKey.Info

        KeyEvent.KEYCODE_CAPTIONS -> PlayerKey.Captions

        else -> PlayerKey.Other
    }

    fun buildKicker(host: MainActivity): String {
        val queue = host.nativeQueue
        val plan = host.nativePlan
        if (queue != null && plan != null) {
            val items = plan.optJSONArray("items")
            val total = items?.length() ?: 0
            val title = queue.optString("title")
            val audience = queue.optString("audience")
            val pos = if (total > 0) "Item ${host.nativeIndex + 1} of $total" else ""
            return listOf(title, audience, pos).filter { it.isNotBlank() }.joinToString(" · ")
        }
        return host.playingEntry?.facts()?.optString("studio").orEmpty()
    }

    fun buildSubtitleLine(host: MainActivity): String {
        val entry = host.playingEntry ?: return ""
        val episode = MainActivity.episodeLine(entry, "")
        val rating = entry.facts().optString("contentRating")
        val year = entry.facts().optString("year")
        return listOf(episode, if (episode.isEmpty()) year else "", rating)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
    }

    fun buildChapters(host: MainActivity): List<PlayerChapterItem> =
        host.playbackMenus.playingChapters().map { c ->
            PlayerChapterItem(
                index = c.index(),
                title = c.title(),
                startMs = c.startMs(),
                endMs = c.endMs(),
                thumb = c.thumb()
            )
        }

    fun buildUpNext(
        host: MainActivity,
        nowWallMs: Long,
        remainingCurrentMs: Long
    ): List<PlayerUpNextItem> {
        val plan = host.nativePlan ?: return emptyList()
        val items = plan.optJSONArray("items") ?: return emptyList()
        val startIdx = host.nativeIndex + 1
        if (startIdx >= items.length()) return emptyList()
        val out = ArrayList<PlayerUpNextItem>()
        var projected = nowWallMs + maxOf(0L, remainingCurrentMs)
        for (i in startIdx until items.length()) {
            val obj = items.optJSONObject(i) ?: continue
            val rawTitle = obj.optString("title").ifEmpty { obj.optString("name") }
            val show = obj.optString("showTitle")
            val title = if (show.isNotEmpty() &&
                rawTitle.isNotEmpty()
            ) {
                "$show · $rawTitle"
            } else {
                rawTitle.ifEmpty { show }
            }
            val durationMs = obj.optLong("durationMs", obj.optLong("duration", 0L))
            val thumb = obj.optString("thumb").ifEmpty { obj.optString("art") }
            out.add(
                PlayerUpNextItem(
                    title = title.ifEmpty { "Queue item ${i + 1}" },
                    subtitle = "",
                    thumb = thumb,
                    durationMs = durationMs,
                    projectedStartMs = projected,
                    isFirst = i == startIdx
                )
            )
            projected += maxOf(0L, durationMs)
        }
        return out
    }

    fun buildCast(entry: PlexCatalog.Entry?): List<PlayerCastItem> {
        if (entry == null) return emptyList()
        val roles = entry.roles() ?: return emptyList()
        val actors = ArrayList<PlayerCastItem>()
        val crew = ArrayList<PlayerCastItem>()
        for (i in 0 until roles.length()) {
            val obj = roles.optJSONObject(i) ?: continue
            val name = obj.optString("name")
            if (name.isEmpty()) continue
            val kind = obj.optString("kind")
            val role = obj.optString("role").ifEmpty { kind }
            val item =
                PlayerCastItem(
                    name = name,
                    role = role,
                    kind = kind,
                    thumb = obj.optString("thumb")
                )
            if (kind.isEmpty() || kind.equals("Actor", ignoreCase = true)) {
                actors.add(item)
            } else {
                crew.add(item)
            }
        }
        return (actors + crew).take(20)
    }

    fun updateFormatChips(
        state: PlayerOsdState,
        host: MainActivity,
        player: ExoPlayer,
        stats: PlaybackStats
    ) {
        val tracks = player.currentTracks
        val videoSel = selectedTrack(tracks, C.TRACK_TYPE_VIDEO)
        val audioSel = selectedTrack(tracks, C.TRACK_TYPE_AUDIO)
        val textSel = selectedTrack(tracks, C.TRACK_TYPE_TEXT)
        val pbTracks = host.playbackTracks
        val plexVideo = pbTracks?.primaryVideoStream()
        val plexAudio = audioSel?.let {
            pbTracks?.streamFor(tracks, C.TRACK_TYPE_AUDIO, it.first, it.second)
        }
        val plexText = textSel?.let {
            pbTracks?.streamFor(tracks, C.TRACK_TYPE_TEXT, it.first, it.second)
        }

        val videoInfo = videoSel?.third?.let { f ->
            StreamFacts.VideoInfo(
                width = f.width,
                height = f.height,
                mimeType = f.sampleMimeType.orEmpty(),
                codecs = f.codecs.orEmpty(),
                colorTransfer = f.colorInfo?.colorTransfer ?: -1,
                frameRate = f.frameRate,
                averageBitrate = f.averageBitrate,
                peakBitrate = f.peakBitrate
            )
        }
        val audioInfo = audioSel?.third?.let { f ->
            StreamFacts.AudioInfo(
                mimeType = f.sampleMimeType.orEmpty(),
                codecs = f.codecs.orEmpty(),
                channelCount = f.channelCount,
                language = f.language.orEmpty(),
                label = f.label.orEmpty(),
                averageBitrate = f.averageBitrate,
                peakBitrate = f.peakBitrate
            )
        }
        val isTextDisabled = player.trackSelectionParameters.disabledTrackTypes.contains(
            C.TRACK_TYPE_TEXT
        )
        val subInfo =
            if (isTextDisabled || textSel == null) {
                StreamFacts.SubtitleInfo(
                    isOff = true,
                    language = "",
                    label = "",
                    mimeType = "",
                    isForced = false
                )
            } else {
                val f = textSel.third
                StreamFacts.SubtitleInfo(
                    isOff = false,
                    language = f.language.orEmpty(),
                    label = f.label.orEmpty(),
                    mimeType = f.sampleMimeType.orEmpty(),
                    isForced = (f.selectionFlags and C.SELECTION_FLAG_FORCED) != 0
                )
            }

        val isMatched = PlaybackSettings.isFrameRateMatched(host.prefs())
        state.videoChipLabel = StreamFacts.videoLabel(videoInfo, plexVideo, isMatched)
        state.audioChipLabel = StreamFacts.audioLabel(audioInfo, plexAudio)
        state.subtitleChipLabel = StreamFacts.subtitleLabel(subInfo, plexText)

        val videoSamples = stats.videoBps.size()
        val audioSamples = stats.audioBps.size()
        val videoBps = StreamFacts.resolveTrackBps(
            measuredAverageBps = stats.averageVideoBps(),
            measuredSamples = videoSamples,
            plexBitrateKbps = plexVideo?.bitrateKbps() ?: 0L,
            formatAverageBitrate = videoInfo?.averageBitrate ?: -1,
            formatPeakBitrate = videoInfo?.peakBitrate ?: -1
        )
        val audioBps = StreamFacts.resolveTrackBps(
            measuredAverageBps = stats.averageAudioBps(),
            measuredSamples = audioSamples,
            plexBitrateKbps = plexAudio?.bitrateKbps() ?: 0L,
            formatAverageBitrate = audioInfo?.averageBitrate ?: -1,
            formatPeakBitrate = audioInfo?.peakBitrate ?: -1
        )
        val plexTotalKbps = host.playingEntry?.facts()?.optLong("bitrate", 0L) ?: 0L
        val totalBps = StreamFacts.resolveTotalBps(videoBps, audioBps, plexTotalKbps)
        state.videoChipRate = StreamFacts.formatRate(videoBps)
        state.audioChipRate = StreamFacts.formatRate(audioBps)
        state.totalBitrateLabel = StreamFacts.formatRate(totalBps)

        val statedTotal = if (plexTotalKbps > 0L) plexTotalKbps * 1000L else -1L
        val statedVideo = (plexVideo?.bitrateKbps() ?: 0L).let { if (it > 0L) it * 1000L else -1L }
        val statedAudio = (plexAudio?.bitrateKbps() ?: 0L).let { if (it > 0L) it * 1000L else -1L }
        stats.setStated(statedTotal, statedVideo, statedAudio)
    }

    fun snapshotStats(stats: PlaybackStats, isConverted: Boolean): PlayerStatsSnapshot {
        val now = SystemClock.elapsedRealtime()
        fun ringValues(ring: StatsRing): List<Float> {
            val n = ring.size()
            if (n <= 0) return emptyList()
            val out = ArrayList<Float>(n)
            for (age in n - 1 downTo 0) out.add(ring.ago(age))
            return out
        }
        fun latestLong(ring: StatsRing): Long {
            val v = ring.latest()
            return if (v.isNaN() || v < 0f) -1L else v.toLong()
        }
        return PlayerStatsSnapshot(
            videoNowBps = latestLong(stats.videoBps),
            videoAvgBps = stats.averageVideoBps(),
            videoStatedBps = stats.statedVideoBps(),
            audioNowBps = latestLong(stats.audioBps),
            audioAvgBps = stats.averageAudioBps(),
            audioStatedBps = stats.statedAudioBps(),
            totalNowBps = latestLong(stats.mediaBps),
            totalStatedBps = stats.statedTotalBps(),
            networkNowBps = latestLong(stats.networkBps),
            networkEstBps = latestLong(stats.estimateBps),
            bufferedSec = stats.bufferedSeconds.latest(),
            verdict = stats.verdict(),
            rebufferCount = stats.rebuffers.count(),
            rebufferSec = stats.rebuffers.ms(now) / 1000f,
            droppedFrames = stats.droppedFrames(),
            fps = stats.framesPerSecond(),
            videoSeries = ringValues(stats.videoBps),
            audioSeries = ringValues(stats.audioBps),
            isConverted = isConverted,
            sampleCount = stats.videoBps.size()
        )
    }

    fun formatClock(ms: Long): String =
        DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(ms))

    fun popoverTitle(kind: PopoverKind): String = when (kind) {
        PopoverKind.Video -> "Video"
        PopoverKind.Audio -> "Audio"
        PopoverKind.Subtitles -> "Subtitles"
        PopoverKind.Speed -> "Playback speed"
    }

    fun popoverChoices(host: MainActivity, kind: PopoverKind): List<PopoverChoice> = when (kind) {
        PopoverKind.Video -> host.playbackMenus.videoChoices()
        PopoverKind.Audio -> host.playbackMenus.trackChoices(C.TRACK_TYPE_AUDIO)
        PopoverKind.Subtitles -> host.playbackMenus.trackChoices(C.TRACK_TYPE_TEXT)
        PopoverKind.Speed -> host.playbackMenus.speedChoices()
    }

    fun chipForPopover(kind: PopoverKind): ControlFocusTarget = when (kind) {
        PopoverKind.Video -> ControlFocusTarget.VideoChip
        PopoverKind.Audio -> ControlFocusTarget.AudioChip
        PopoverKind.Subtitles -> ControlFocusTarget.SubtitlesChip
        PopoverKind.Speed -> ControlFocusTarget.SpeedChip
    }

    fun selectPopoverChoice(host: MainActivity, kind: PopoverKind, index: Int) {
        when (kind) {
            PopoverKind.Video -> host.playbackMenus.selectVideoChoice(index)
            PopoverKind.Audio -> host.playbackMenus.selectTrackChoice(C.TRACK_TYPE_AUDIO, index)
            PopoverKind.Subtitles -> host.playbackMenus.selectTrackChoice(C.TRACK_TYPE_TEXT, index)
            PopoverKind.Speed -> host.playbackMenus.selectSpeedChoice(index)
        }
    }

    fun initMetadata(state: PlayerOsdState, host: MainActivity) {
        val entry = host.playingEntry
        state.kicker = buildKicker(host)
        state.title = entry?.primary().orEmpty().ifEmpty { "Now playing" }
        state.subtitleLine = buildSubtitleLine(host)
        state.statusText = host.status?.text?.toString().orEmpty().ifEmpty { "Opening video…" }
        state.hasNextQueueItem = host.nativePlan != null
        state.hasFullQueue = host.nativePlan != null && host.nativeQueue != null
        state.isConverted = host.conversionPlayback.conversion != null
        state.skipBackSec = SkipIntervals.valid(PlaybackSettings.back(host.prefs()))
        state.skipForwardSec =
            (
                SkipIntervals.forwardMs(
                    entry?.duration() ?: -1L,
                    PlaybackSettings.forwardShort(host.prefs()),
                    PlaybackSettings.forwardLong(host.prefs())
                ) / 1000L
                ).toInt()
        state.chapters = buildChapters(host)
        state.cast = buildCast(entry)
    }

    fun refreshTimelineState(state: PlayerOsdState, host: MainActivity, player: ExoPlayer) {
        val pos = maxOf(0L, player.currentPosition)
        val dur = maxOf(0L, host.playerScreen.playingDuration())
        state.isPlaying = player.playWhenReady && player.playerError == null
        state.positionMs = pos
        state.bufferedMs = maxOf(pos, player.bufferedPosition)
        state.durationMs = dur
        state.sectionFloorMs = host.sectionFloor
        state.sectionEndMs = host.sectionEnd
        state.playbackSpeed = player.playbackParameters.speed
        state.isConverted = host.conversionPlayback.conversion != null
        val currentStatus = host.status?.text?.toString().orEmpty()
        if (currentStatus.isNotEmpty() && currentStatus != state.statusText) {
            state.statusText = currentStatus
        }
        val nowWall = System.currentTimeMillis()
        state.clockText = formatClock(nowWall)
        val remaining = maxOf(0L, dur - pos)
        state.endsAtText = if (dur > 0L) "Ends ${formatClock(nowWall + remaining)}" else ""
        if (state.mode == OsdMode.Rows || state.upNext.isEmpty()) {
            state.upNext = buildUpNext(host, nowWall, remaining)
        }
    }

    private fun selectedTrack(tracks: Tracks, type: Int): Triple<Tracks.Group, Int, Format>? {
        for (group in tracks.groups) {
            if (group.type != type) continue
            for (i in 0 until group.length) {
                if (group.isTrackSelected(i)) return Triple(group, i, group.getTrackFormat(i))
            }
        }
        return null
    }
}
