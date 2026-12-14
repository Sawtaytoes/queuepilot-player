package dev.queuepilot.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import java.util.Locale

private val ThumbWidth = 192.dp
private val ThumbHeight = 108.dp
private val ThumbShape = RoundedCornerShape(TvTheme.RADIUS_MD.dp)

/**
 * Plex-style player timeline: elapsed / remaining times, 6->8 dp track with buffered and played
 * ranges, chapter tick marks, glowing focus knob, and an anchored BIF thumbnail bubble shown on
 * both instant taps and holds.
 */
@Composable
internal fun PlayerTimeline(
    state: PlayerOsdState,
    timelineFocus: FocusRequester,
    isInteractive: Boolean,
    modifier: Modifier = Modifier,
    onSeekTo: (Long) -> Unit = {}
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val interaction = remember { MutableInteractionSource() }
    val isFocused by interaction.collectIsFocusedAsState()
    LaunchedEffect(isFocused) {
        if (isFocused) state.focusZone = FocusZone.Timeline
    }
    val duration = maxOf(1L, state.durationMs)
    val pos = state.displayedPositionMs.coerceIn(0L, duration)
    val fraction = (pos.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
    val bufferedFraction = (state.bufferedMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
    val remainingMs = maxOf(0L, state.durationMs - pos)
    val chapterName =
        state.chapters.lastOrNull { it.startMs <= pos }?.title.orEmpty()
    val showBubble = state.isScrubbing || state.mode == OsdMode.SeekHud

    Column(modifier.fillMaxWidth()) {
        if (showBubble) {
            SeekThumbnailBubble(
                fraction = fraction,
                positionMs = pos,
                speedLabel = state.scrubSpeedLabel,
                chapterName = chapterName,
                bitmap = state.previewBitmap,
                frameLabel = state.previewFrameLabel
            )
            Spacer(Modifier.height(10.dp))
        }
        Row(
            Modifier.fillMaxWidth().height(20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                formatDurationClock(pos),
                style = type.titleMedium,
                color = colors.onBackground,
                maxLines = 1
            )
            Text(
                "−${formatDurationClock(remainingMs)}",
                style = type.bodyMedium,
                color = colors.onSurfaceVariant,
                maxLines = 1
            )
        }
        Spacer(Modifier.height(6.dp))
        val trackRest = QueuePilotTvColors.trackRest
        val trackBuffered = QueuePilotTvColors.trackBuffered
        val playedColor = colors.secondary
        val tickColor = QueuePilotTvColors.osdScrim
        val knobColor = colors.onBackground
        val ringColor = colors.border
        val glowColor = QueuePilotTvColors.accentGlow
        val focusMod =
            if (isInteractive) {
                Modifier
                    .focusRequester(timelineFocus)
                    .onFocusChanged { if (it.isFocused) state.focusZone = FocusZone.Timeline }
                    .focusable(interactionSource = interaction)
                    .pointerInput(duration) {
                        detectTapGestures { offset ->
                            if (size.width > 0) {
                                val frac = (offset.x / size.width).coerceIn(0f, 1f)
                                onSeekTo((frac * duration).toLong())
                            }
                        }
                    }
            } else {
                Modifier
            }
        Box(
            focusMod
                .fillMaxWidth()
                .height(24.dp)
                .semantics {
                    contentDescription =
                        "Timeline, ${formatDurationClock(
                            pos
                        )} of ${formatDurationClock(state.durationMs)}"
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val trackHeight = (if (isFocused) 8.dp else 6.dp).toPx()
                val centerY = size.height / 2f
                val top = centerY - trackHeight / 2f
                val radius = CornerRadius(trackHeight / 2f, trackHeight / 2f)
                drawRoundRect(
                    color = trackRest,
                    topLeft = Offset(0f, top),
                    size = Size(size.width, trackHeight),
                    cornerRadius = radius
                )
                if (bufferedFraction > 0f) {
                    drawRoundRect(
                        color = trackBuffered,
                        topLeft = Offset(0f, top),
                        size = Size(size.width * bufferedFraction, trackHeight),
                        cornerRadius = radius
                    )
                }
                if (fraction > 0f) {
                    drawRoundRect(
                        color = playedColor,
                        topLeft = Offset(0f, top),
                        size = Size(size.width * fraction, trackHeight),
                        cornerRadius = radius
                    )
                }
                val tickWidth = 2.dp.toPx()
                val tickHeight = 10.dp.toPx()
                for (chapter in state.chapters) {
                    if (chapter.startMs <= 0L || chapter.startMs >= duration) continue
                    val x = size.width * (chapter.startMs.toFloat() / duration.toFloat())
                    drawRect(
                        color = tickColor,
                        topLeft = Offset(x - tickWidth / 2f, centerY - tickHeight / 2f),
                        size = Size(tickWidth, tickHeight)
                    )
                }
                val knobX = (size.width * fraction).coerceIn(8.dp.toPx(), size.width - 8.dp.toPx())
                if (isFocused || state.isScrubbing) {
                    drawCircle(
                        color = glowColor,
                        radius = 16.dp.toPx(),
                        center = Offset(knobX, centerY)
                    )
                    drawCircle(
                        color = ringColor,
                        radius = 11.dp.toPx(),
                        center = Offset(knobX, centerY)
                    )
                }
                drawCircle(
                    color = knobColor,
                    radius = (if (isFocused) 8.dp else 7.dp).toPx(),
                    center = Offset(knobX, centerY)
                )
            }
        }
    }
}

@Composable
private fun SeekThumbnailBubble(
    fraction: Float,
    positionMs: Long,
    speedLabel: String,
    chapterName: String,
    bitmap: androidx.compose.ui.graphics.ImageBitmap?,
    frameLabel: String
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val bubbleWidth = if (bitmap != null) ThumbWidth else 148.dp
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val rawCenter = maxWidth * fraction
        val left = (rawCenter - bubbleWidth / 2).coerceIn(0.dp, maxOf(0.dp, maxWidth - bubbleWidth))
        Column(
            Modifier
                .offset(x = left)
                .width(bubbleWidth)
                .semantics(mergeDescendants = true) {
                    val base = "Seek preview, ${formatDurationClock(positionMs)}"
                    contentDescription =
                        if (frameLabel.isNotEmpty()) "$base, $frameLabel" else base
                },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (bitmap != null) {
                Box(
                    Modifier
                        .size(ThumbWidth, ThumbHeight)
                        .shadow(14.dp, ThumbShape, clip = false)
                        .clip(ThumbShape)
                        .background(colors.surface)
                        .border(BorderStroke(2.dp, colors.onBackground), ThumbShape)
                ) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                    if (speedLabel.isNotEmpty()) {
                        Text(
                            speedLabel,
                            style = type.labelMedium,
                            color = colors.onSecondary,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp)
                                .background(
                                    colors.secondary,
                                    RoundedCornerShape(TvTheme.RADIUS_SM.dp)
                                )
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
            Row(
                Modifier
                    .background(
                        QueuePilotTvColors.osdPanel,
                        RoundedCornerShape(TvTheme.RADIUS_SM.dp)
                    )
                    .border(
                        BorderStroke(1.dp, QueuePilotTvColors.osdChipBorder),
                        RoundedCornerShape(TvTheme.RADIUS_SM.dp)
                    )
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    formatDurationClock(positionMs),
                    style = type.titleMedium,
                    color = colors.onBackground,
                    maxLines = 1
                )
                if (bitmap == null && speedLabel.isNotEmpty()) {
                    Text(
                        speedLabel,
                        style = type.labelMedium,
                        color = colors.secondary,
                        maxLines = 1
                    )
                }
            }
            if (chapterName.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    chapterName,
                    style = type.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

internal fun formatDurationClock(ms: Long): String {
    val totalSeconds = maxOf(0L, ms / 1000L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds / 60L) % 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.ROOT, "%d:%02d", minutes, seconds)
    }
}
