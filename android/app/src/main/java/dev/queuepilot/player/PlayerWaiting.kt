package dev.queuepilot.player

import android.os.Handler
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import java.io.IOException
import kotlin.math.abs

/** What the player says while the viewer waits for video, by how long and why. */
internal object WaitingText {
    /** A short wait, as after a skip, shows nothing. */
    const val MARK_AFTER_MS = 1_000L
    const val NOTE_AFTER_MS = 15_000L
    private const val REFUSALS = 2

    /** [refusals] counts HTTP 503 answers since the video last came through ([Refusals]). */
    fun note(waitedMs: Long, refusals: Int): String = when {
        waitedMs < MARK_AFTER_MS -> ""
        refusals >= REFUSALS -> "The media server stopped sending this video. Trying again…"
        waitedMs >= NOTE_AFTER_MS -> "Still waiting for the video"
        else -> ""
    }
}

/**
 * Counts how often the server refused the video with none of it arriving in between. The end of
 * the buffer shows that: a direct file loads as one piece, so no event marks a retry that worked.
 */
@androidx.media3.common.util.UnstableApi
internal class Refusals {
    private var count = 0
    private var bufferedAtMs = 0L

    fun add(error: IOException, bufferedMs: Long) {
        if ((error as? PlexDataSource.RefusedException)?.status != SERVICE_UNAVAILABLE) return
        count = count(bufferedMs) + 1
        bufferedAtMs = bufferedMs
    }

    /** Video plays again, or the viewer went elsewhere in it: earlier refusals say nothing now. */
    fun forget() {
        count = 0
    }

    fun count(bufferedMs: Long): Int {
        if (abs(bufferedMs - bufferedAtMs) > SAME_BUFFER_MS) count = 0
        return count
    }

    private companion object {
        const val SERVICE_UNAVAILABLE = 503

        /** The player can learn of the last of its buffer just after the first refusal. */
        const val SAME_BUFFER_MS = 1_000L
    }
}

/**
 * Tells the player's screen when playback waits for data: [PlayerOsdState.isWaiting] after a
 * second, then a line that says why. A pause, an error, or a video that plays again ends it.
 * An error sets [PlayerOsdState.isFailed] until the player tries again.
 */
@androidx.media3.common.util.UnstableApi
internal class PlayerWaitWatcher(
    private val player: ExoPlayer,
    private val state: PlayerOsdState,
    private val handler: Handler
) : AnalyticsListener {
    private var startedAt = NOT_WAITING
    private val refusals = Refusals()
    private val tick = Runnable { update() }

    init {
        player.addAnalyticsListener(this)
    }

    override fun onPlaybackStateChanged(eventTime: AnalyticsListener.EventTime, state: Int) {
        if (state == Player.STATE_READY) refusals.forget()
        update()
    }

    override fun onPositionDiscontinuity(
        eventTime: AnalyticsListener.EventTime,
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int
    ) {
        if (reason == Player.DISCONTINUITY_REASON_SEEK) refusals.forget()
    }

    override fun onPlayWhenReadyChanged(
        eventTime: AnalyticsListener.EventTime,
        playWhenReady: Boolean,
        reason: Int
    ) = update()

    override fun onPlayerErrorChanged(
        eventTime: AnalyticsListener.EventTime,
        error: PlaybackException?
    ) {
        state.isFailed = error != null
        update()
    }

    override fun onLoadError(
        eventTime: AnalyticsListener.EventTime,
        loadEventInfo: LoadEventInfo,
        mediaLoadData: MediaLoadData,
        error: IOException,
        wasCanceled: Boolean
    ) {
        val isSubtitle = player.currentMediaItem?.localConfiguration?.subtitleConfigurations
            ?.any { it.uri == loadEventInfo.dataSpec.uri } == true
        if (!wasCanceled && !isSubtitle) refusals.add(error, player.bufferedPosition)
        update()
    }

    /** Also clears the mark: the old player's screen stays up while the next item is asked for. */
    fun close() {
        player.removeAnalyticsListener(this)
        clear()
        state.isFailed = false
    }

    private fun clear() {
        handler.removeCallbacks(tick)
        startedAt = NOT_WAITING
        state.isWaiting = false
    }

    private fun update() {
        if (player.playbackState != Player.STATE_BUFFERING || !player.playWhenReady) return clear()
        handler.removeCallbacks(tick)
        val now = SystemClock.elapsedRealtime()
        if (startedAt == NOT_WAITING) startedAt = now
        val waited = now - startedAt
        state.isWaiting = waited >= WaitingText.MARK_AFTER_MS
        state.waitingNote = WaitingText.note(waited, refusals.count(player.bufferedPosition))
        handler.postDelayed(tick, TICK_MS)
    }

    private companion object {
        const val NOT_WAITING = -1L
        const val TICK_MS = 500L
    }
}

/**
 * A turning ring in the middle of the picture, with a line under it when the wait is long. After
 * an error, the line alone says what happened.
 */
@Composable
internal fun PlayerWaitingMark(state: PlayerOsdState, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = state.isWaiting || state.isFailed,
        modifier = modifier,
        enter = fadeIn(tween(FADE_MS)),
        exit = fadeOut(tween(FADE_MS))
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (!state.isFailed) TurningRing()
            val note = if (state.isFailed) state.statusText else state.waitingNote
            if (note.isNotEmpty()) {
                Text(
                    note,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .padding(top = 16.dp)
                        .widthIn(max = NOTE_WIDTH)
                        .background(
                            QueuePilotTvColors.osdPanel,
                            RoundedCornerShape(TvTheme.RADIUS_MD.dp)
                        )
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
        }
    }
}

/** On its own dark disc, so it stays visible over a bright picture. */
@Composable
private fun TurningRing() {
    val turn = rememberInfiniteTransition(label = "waiting").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            tween(TURN_MS, easing = LinearEasing),
            RepeatMode.Restart
        ),
        label = "turn"
    )
    val ring = MaterialTheme.colorScheme.secondary
    val rest = QueuePilotTvColors.trackRest
    Canvas(
        Modifier
            .background(QueuePilotTvColors.osdPanel, CircleShape)
            .padding(14.dp)
            .size(RING_SIZE)
            .graphicsLayer { rotationZ = turn.value }
            .semantics { contentDescription = "Loading" }
    ) {
        val line = RING_LINE.toPx()
        val corner = Offset(line / 2, line / 2)
        val box = Size(size.width - line, size.height - line)
        drawArc(rest, 0f, 360f, false, corner, box, style = Stroke(line))
        drawArc(ring, 0f, 90f, false, corner, box, style = Stroke(line, cap = StrokeCap.Round))
    }
}

private const val FADE_MS = 200
private const val TURN_MS = 1_100
private val RING_SIZE = 56.dp
private val RING_LINE = 5.dp
private val NOTE_WIDTH = 560.dp
