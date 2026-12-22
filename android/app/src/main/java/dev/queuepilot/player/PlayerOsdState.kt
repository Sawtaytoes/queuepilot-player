package dev.queuepilot.player

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap

/** One selectable track or speed row inside a bottom-right [PlayerPopover]. */
internal data class PopoverChoice(
    val id: String,
    val title: String,
    val detail: String,
    val isSelected: Boolean,
    val isAction: Boolean = false
)

/** One chapter card in the Chapters row below the timeline. */
internal data class PlayerChapterItem(
    val index: Int,
    val title: String,
    val startMs: Long,
    val endMs: Long,
    val thumb: String
)

/** One upcoming queue item in the Up next row below Chapters. */
internal data class PlayerUpNextItem(
    val title: String,
    val subtitle: String,
    val thumb: String,
    val durationMs: Long,
    val projectedStartMs: Long,
    val isFirst: Boolean
)

/** One person in the Cast & X-Ray row. */
internal data class PlayerCastItem(
    val name: String,
    val role: String,
    val kind: String,
    val thumb: String
)

/** Snapshot of [PlaybackStats] for the top-right Info panel and live bitrate chips. */
internal data class PlayerStatsSnapshot(
    val videoNowBps: Long = -1L,
    val videoAvgBps: Long = -1L,
    val videoStatedBps: Long = -1L,
    val audioNowBps: Long = -1L,
    val audioAvgBps: Long = -1L,
    val audioStatedBps: Long = -1L,
    val totalNowBps: Long = -1L,
    val totalStatedBps: Long = -1L,
    val networkNowBps: Long = -1L,
    val networkEstBps: Long = -1L,
    val bufferedSec: Float = Float.NaN,
    val verdict: Sustainability = Sustainability.UNKNOWN,
    val rebufferCount: Int = 0,
    val rebufferSec: Float = 0f,
    val droppedFrames: Long = 0L,
    val fps: Float = Float.NaN,
    val videoSeries: List<Float> = emptyList(),
    val audioSeries: List<Float> = emptyList(),
    val isConverted: Boolean = false,
    val sampleCount: Int = 0
)

/** Focus target requested when transitioning into Controls or closing a Popover. */
internal enum class ControlFocusTarget {
    PlayPause,
    Timeline,
    AudioChip,
    SubtitlesChip,
    VideoChip,
    SpeedChip,
    InfoChip,
    SkipMarker
}

/**
 * Compose state holder for the Plex-style player OSD. All mutations run on the main thread from
 * [PlayerOsdBridge] or user interaction inside [PlayerOsd].
 */
@Stable
internal class PlayerOsdState {
    var mode by mutableStateOf(OsdMode.Hidden)
    var focusZone by mutableStateOf(FocusZone.Transport)
    var focusRequest by mutableStateOf(ControlFocusTarget.PlayPause)
    var focusToken by mutableIntStateOf(0)

    var popover by mutableStateOf<PopoverKind?>(null)
    var popoverChoices by mutableStateOf<List<PopoverChoice>>(emptyList())
    var popoverTitle by mutableStateOf("")

    var isInfoVisible by mutableStateOf(false)
    var isInfoPinned by mutableStateOf(false)

    // Media metadata and live clock
    var kicker by mutableStateOf("")
    var title by mutableStateOf("")
    var subtitleLine by mutableStateOf("")
    var clockText by mutableStateOf("")
    var endsAtText by mutableStateOf("")
    var statusText by mutableStateOf("")

    // Waiting for video ([PlayerWaitWatcher])
    var isWaiting by mutableStateOf(false)
    var waitingNote by mutableStateOf("")

    /** The video stopped with an error; [failureText] says which. */
    var isFailed by mutableStateOf(false)
    var failureText by mutableStateOf("")

    // Playback progress
    var isPlaying by mutableStateOf(false)
    var positionMs by mutableLongStateOf(0L)
    var bufferedMs by mutableLongStateOf(0L)
    var durationMs by mutableLongStateOf(0L)
    var sectionFloorMs by mutableLongStateOf(0L)
    var sectionEndMs by mutableLongStateOf(-1L)
    var skipBackSec by mutableIntStateOf(10)
    var skipForwardSec by mutableIntStateOf(10)
    var playbackSpeed by mutableFloatStateOf(1f)
    var hasNextQueueItem by mutableStateOf(false)
    var hasFullQueue by mutableStateOf(false)
    var isConverted by mutableStateOf(false)

    // Scrub / seek HUD state
    var isScrubbing by mutableStateOf(false)
    var isHoldingSeek by mutableStateOf(false)

    /**
     * The scrub is a skip button's burst, which has already sought. It only joins quick presses and
     * shows the preview, so timeline keys treat it as no scrub: Center toggles play, Back hides.
     */
    var isSkipBurst = false
    var scrubTargetMs by mutableLongStateOf(0L)
    var scrubSpeedLabel by mutableStateOf("")
    var previewBitmap by mutableStateOf<ImageBitmap?>(null)
    var previewFrameLabel by mutableStateOf("")

    // Skip Intro / Skip Credits prompt
    var skipMarkerLabel by mutableStateOf<String?>(null)
    var isSkipPromptFocused by mutableStateOf(false)

    // Format chips & live bitrates
    var videoChipLabel by mutableStateOf("Video")
    var videoChipRate by mutableStateOf("")
    var audioChipLabel by mutableStateOf("Audio")
    var audioChipRate by mutableStateOf("")
    var subtitleChipLabel by mutableStateOf("Off")
    var totalBitrateLabel by mutableStateOf("")
    var stats by mutableStateOf(PlayerStatsSnapshot())

    // Stacked rows (Down from Controls or Hidden)
    var chapters by mutableStateOf<List<PlayerChapterItem>>(emptyList())
    var upNext by mutableStateOf<List<PlayerUpNextItem>>(emptyList())
    var cast by mutableStateOf<List<PlayerCastItem>>(emptyList())

    // Last focused transport target so Up from Rows restores it cleanly.
    var lastTransportTarget by mutableStateOf(ControlFocusTarget.PlayPause)

    val displayedPositionMs: Long
        get() = if (isScrubbing) scrubTargetMs else positionMs

    val hasRows: Boolean
        get() = chapters.isNotEmpty() || upNext.isNotEmpty() || cast.isNotEmpty() || hasFullQueue

    /** The open Info panel's Pin button is on screen and the transport row can reach it. */
    val isPinReachable: Boolean
        get() = (isInfoVisible || isInfoPinned) && mode == OsdMode.Controls && popover == null

    /** Pin owns [FocusZone.InfoPanel] only while focused, including when the panel goes away. */
    fun onPinFocusChanged(isFocused: Boolean) {
        if (isFocused) {
            focusZone = FocusZone.InfoPanel
        } else if (focusZone == FocusZone.InfoPanel) {
            focusZone = FocusZone.Transport
        }
    }

    fun requestControlFocus(target: ControlFocusTarget) {
        focusRequest = target
        focusToken++
    }

    fun keyState(): PlayerKeyState = PlayerKeyState(
        mode = mode,
        focusZone = focusZone,
        hasSkipPrompt = skipMarkerLabel != null,
        isSkipPromptFocused = isSkipPromptFocused,
        isTimelineScrubbing = isScrubbing && !isSkipBurst,
        isHoldingSeek = isHoldingSeek,
        popover = popover
    )
}

/** Callbacks from Compose [PlayerOsd] back to [PlayerOsdBridge] / [MainActivity]. */
internal interface PlayerOsdCallbacks {
    fun onTogglePlayPause()
    fun onSkipBack()
    fun onSkipForward()
    fun onNextQueueItem()
    fun onOpenFullQueue()
    fun onBackToTitle()
    fun onOpenPopover(kind: PopoverKind)
    fun onSelectPopoverChoice(kind: PopoverKind, index: Int)
    fun onToggleInfo()
    fun onTogglePinInfo()
    fun onSkipMarker()
    fun onSelectChapter(startMs: Long)
    fun onSeekTo(positionMs: Long)
    fun onSelectCast(person: PlayerCastItem)
    fun onOpenRows()
    fun onCloseRows()
    fun onUserActivity()
    fun onLoadArtwork(thumb: String, widthPx: Int, heightPx: Int, done: (ImageBitmap) -> Unit)
    fun onLoadCastPhoto(thumb: String, done: (ImageBitmap) -> Unit)
    fun onLoadChapterBif(startMs: Long, done: (ImageBitmap) -> Unit)
    fun formatClock(ms: Long): String
}

/** The hint under the transport row naming what Down opens. */
internal fun buildRowsHint(state: PlayerOsdState): String {
    val parts = buildList {
        if (state.chapters.isNotEmpty()) add("Chapters")
        if (state.upNext.isNotEmpty()) add("Up next")
        if (state.cast.isNotEmpty()) add("Cast")
    }
    return if (parts.isEmpty()) "" else "▾ " + parts.joinToString(" · ")
}
