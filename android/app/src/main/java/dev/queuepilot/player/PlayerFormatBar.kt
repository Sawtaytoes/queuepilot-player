package dev.queuepilot.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import kotlin.math.abs

internal class TransportFocusers {
    val playPause = FocusRequester()
    val videoChip = FocusRequester()
    val audioChip = FocusRequester()
    val subtitlesChip = FocusRequester()
    val speedChip = FocusRequester()
    val infoChip = FocusRequester()

    fun forTarget(target: ControlFocusTarget): FocusRequester? = when (target) {
        ControlFocusTarget.PlayPause -> playPause
        ControlFocusTarget.VideoChip -> videoChip
        ControlFocusTarget.AudioChip -> audioChip
        ControlFocusTarget.SubtitlesChip -> subtitlesChip
        ControlFocusTarget.SpeedChip -> speedChip
        ControlFocusTarget.InfoChip -> infoChip
        else -> null
    }

    fun forPopover(kind: PopoverKind): FocusRequester = when (kind) {
        PopoverKind.Video -> videoChip
        PopoverKind.Audio -> audioChip
        PopoverKind.Subtitles -> subtitlesChip
        PopoverKind.Speed -> speedChip
    }
}

private val ChipShape = RoundedCornerShape(TvTheme.RADIUS_FULL.dp)

/**
 * Plex-style bottom transport and format chip bar:
 * - Left: Skip back, Play/Pause (52 dp), Skip forward, Next queue item, Back to title
 * - Right: Video, Audio, Subtitles, Speed, and Info (total bitrate) chips
 */
@Composable
internal fun PlayerFormatBar(
    state: PlayerOsdState,
    callbacks: PlayerOsdCallbacks,
    focusers: TransportFocusers,
    timelineFocus: FocusRequester,
    modifier: Modifier = Modifier
) {
    val downToRows = Modifier.focusProperties {
        canFocus = true
        up = timelineFocus
        down = FocusRequester.Cancel
    }
    Row(
        modifier
            .fillMaxWidth()
            .focusGroup()
            .onFocusChanged { if (it.hasFocus) state.focusZone = FocusZone.Transport },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            TransportCircleButton(
                icon = R.drawable.lucide_rotate_ccw,
                badge = state.skipBackSec.toString(),
                description = "Rewind ${state.skipBackSec} seconds",
                size = 44.dp,
                onClick = callbacks::onSkipBack,
                onFocus = { state.lastTransportTarget = ControlFocusTarget.PlayPause },
                modifier = downToRows
            )
            TransportCircleButton(
                icon = if (state.isPlaying) R.drawable.lucide_pause else R.drawable.lucide_play,
                badge = "",
                description = if (state.isPlaying) "Pause" else "Play",
                size = 52.dp,
                onClick = callbacks::onTogglePlayPause,
                onFocus = { state.lastTransportTarget = ControlFocusTarget.PlayPause },
                modifier = downToRows.focusRequester(focusers.playPause)
            )
            TransportCircleButton(
                icon = R.drawable.lucide_rotate_cw,
                badge = state.skipForwardSec.toString(),
                description = "Fast-forward ${state.skipForwardSec} seconds",
                size = 44.dp,
                onClick = callbacks::onSkipForward,
                onFocus = { state.lastTransportTarget = ControlFocusTarget.PlayPause },
                modifier = downToRows
            )
            if (state.hasNextQueueItem) {
                TransportCircleButton(
                    icon = R.drawable.lucide_skip_forward,
                    badge = "",
                    description = "Next queue item",
                    size = 44.dp,
                    onClick = callbacks::onNextQueueItem,
                    onFocus = { state.lastTransportTarget = ControlFocusTarget.PlayPause },
                    modifier = downToRows
                )
            }
            if (state.hasRows) {
                TransportCircleButton(
                    icon = R.drawable.lucide_list_video,
                    badge = "",
                    description = "Chapters and Up next",
                    size = 44.dp,
                    onClick = callbacks::onOpenRows,
                    onFocus = { state.lastTransportTarget = ControlFocusTarget.PlayPause },
                    modifier = downToRows
                )
            }
            TransportCircleButton(
                icon = R.drawable.lucide_arrow_left,
                badge = "",
                description = "Back to title",
                size = 44.dp,
                onClick = callbacks::onBackToTitle,
                onFocus = { state.lastTransportTarget = ControlFocusTarget.PlayPause },
                modifier = downToRows
            )
        }
        Spacer(Modifier.width(8.dp))
        Row(
            Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)
        ) {
            FormatChip(
                icon = R.drawable.lucide_monitor_play,
                label = state.videoChipLabel,
                rate = state.videoChipRate,
                description = "Video, ${state.videoChipLabel}",
                isActive = state.popover == PopoverKind.Video,
                onClick = { callbacks.onOpenPopover(PopoverKind.Video) },
                onFocus = { state.lastTransportTarget = ControlFocusTarget.VideoChip },
                modifier = downToRows.weight(1f, fill = false).focusRequester(focusers.videoChip)
            )
            FormatChip(
                icon = R.drawable.lucide_audio_lines,
                label = state.audioChipLabel,
                rate = state.audioChipRate,
                description = "Audio, ${state.audioChipLabel}",
                isActive = state.popover == PopoverKind.Audio,
                onClick = { callbacks.onOpenPopover(PopoverKind.Audio) },
                onFocus = { state.lastTransportTarget = ControlFocusTarget.AudioChip },
                modifier = downToRows.focusRequester(focusers.audioChip)
            )
            FormatChip(
                icon =
                    if (state.subtitleChipLabel == "Off") {
                        R.drawable.lucide_captions_off
                    } else {
                        R.drawable.lucide_captions
                    },
                label = state.subtitleChipLabel,
                rate = "",
                description = "Subtitles, ${state.subtitleChipLabel}",
                isActive = state.popover == PopoverKind.Subtitles,
                onClick = { callbacks.onOpenPopover(PopoverKind.Subtitles) },
                onFocus = { state.lastTransportTarget = ControlFocusTarget.SubtitlesChip },
                modifier = downToRows.focusRequester(focusers.subtitlesChip)
            )
            val speedText = if (abs(state.playbackSpeed - 1f) <
                0.01f
            ) {
                ""
            } else {
                formatSpeed(state.playbackSpeed)
            }
            FormatChip(
                icon = R.drawable.lucide_gauge,
                label = speedText,
                rate = "",
                description = "Playback speed, ${speedText.ifEmpty { "1×" }}",
                isActive = state.popover == PopoverKind.Speed,
                onClick = { callbacks.onOpenPopover(PopoverKind.Speed) },
                onFocus = { state.lastTransportTarget = ControlFocusTarget.SpeedChip },
                modifier = downToRows.focusRequester(focusers.speedChip)
            )
            FormatChip(
                icon = R.drawable.lucide_info,
                label = state.totalBitrateLabel,
                rate = "",
                description =
                    if (state.totalBitrateLabel.isNotEmpty()) {
                        "Playback info, ${state.totalBitrateLabel}"
                    } else {
                        "Playback info"
                    },
                isActive = state.isInfoVisible,
                onClick = callbacks::onToggleInfo,
                onFocus = { state.lastTransportTarget = ControlFocusTarget.InfoChip },
                modifier = downToRows.focusRequester(focusers.infoChip)
            )
        }
    }
}

@Composable
private fun TransportCircleButton(
    icon: Int,
    badge: String,
    description: String,
    size: Dp,
    onClick: () -> Unit,
    onFocus: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val isFocused by interaction.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.08f else 1f,
        animationSpec = tween(120),
        label = "transportScale"
    )
    Box(
        modifier
            .size(size)
            .zIndex(if (isFocused) 1f else 0f)
            .onFocusChanged { if (it.isFocused) onFocus() }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(if (isFocused) colors.inverseSurface else QueuePilotTvColors.osdChip)
            .border(
                BorderStroke(
                    if (isFocused) TvTheme.FOCUS_RING_WIDTH.dp else 1.dp,
                    if (isFocused) colors.border else QueuePilotTvColors.osdChipBorder
                ),
                CircleShape
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        val ink = if (isFocused) colors.inverseOnSurface else colors.onBackground
        Icon(
            painterResource(icon),
            contentDescription = null,
            modifier = Modifier.size(if (size >= 50.dp) 24.dp else 20.dp),
            tint = ink
        )
        if (badge.isNotEmpty()) {
            Text(
                badge,
                style = MaterialTheme.typography.labelSmall,
                color = ink,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun FormatChip(
    icon: Int,
    label: String,
    rate: String,
    description: String,
    isActive: Boolean,
    onClick: () -> Unit,
    onFocus: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val interaction = remember { MutableInteractionSource() }
    val isFocused by interaction.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.06f else 1f,
        animationSpec = tween(120),
        label = "chipScale"
    )
    val bg =
        when {
            isFocused -> colors.inverseSurface
            isActive -> colors.primaryContainer
            else -> QueuePilotTvColors.osdChip
        }
    val borderColor =
        when {
            isFocused -> colors.border
            isActive -> colors.secondary
            else -> QueuePilotTvColors.osdChipBorder
        }
    val primaryInk = if (isFocused) colors.inverseOnSurface else colors.onBackground
    val secondaryInk =
        if (isFocused) colors.inverseOnSurface.copy(alpha = 0.72f) else colors.onSurfaceVariant
    Row(
        modifier
            .height(36.dp)
            .zIndex(if (isFocused) 1f else 0f)
            .onFocusChanged { if (it.isFocused) onFocus() }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(ChipShape)
            .background(bg)
            .border(
                BorderStroke(if (isFocused) TvTheme.FOCUS_RING_WIDTH.dp else 1.dp, borderColor),
                ChipShape
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .semantics(mergeDescendants = true) { contentDescription = description }
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = primaryInk
        )
        if (label.isNotEmpty()) {
            Text(
                label,
                style = type.labelSmall,
                color = primaryInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
        }
        if (rate.isNotEmpty()) {
            Box(Modifier.width(1.dp).height(14.dp).background(secondaryInk.copy(alpha = 0.35f)))
            Text(
                rate,
                style = type.labelSmall,
                color = secondaryInk,
                maxLines = 1
            )
        }
    }
}

private fun formatSpeed(speed: Float): String =
    if (speed == speed.toInt().toFloat()) "${speed.toInt()}×" else "$speed×"
