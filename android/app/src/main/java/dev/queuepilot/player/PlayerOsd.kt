package dev.queuepilot.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text

private val SafeH = 48.dp
private val SafeV = 27.dp

/**
 * Root composable for the Plex-style player OSD: translucent top/bottom scrims that keep the
 * center video unobstructed, minimal SeekHud, full Controls with format/bitrate chips, stacked
 * Chapters / Up next / Cast rows, right-anchored Popovers, top-right Info panel, and Skip button.
 */
@Composable
internal fun PlayerOsd(
    state: PlayerOsdState,
    callbacks: PlayerOsdCallbacks,
    modifier: Modifier = Modifier
) {
    val timelineFocus = remember { FocusRequester() }
    val skipFocus = remember { FocusRequester() }
    val transportFocusers = remember { TransportFocusers() }
    val isControlsOrRows = state.mode == OsdMode.Controls || state.mode == OsdMode.Rows

    Box(modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = isControlsOrRows,
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(200)),
            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()
        ) { TopBand(state) }

        AnimatedVisibility(
            visible = state.isInfoVisible || state.isInfoPinned,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 82.dp, end = SafeH)
        ) {
            PlayerInfoPanel(
                stats = state.stats,
                isPinned = state.isInfoPinned,
                isInteractive = isControlsOrRows && state.popover == null,
                onTogglePin = callbacks::onTogglePinInfo
            )
        }

        val skipLabel = state.skipMarkerLabel
        if (skipLabel != null) {
            val bottomOffset = when (state.mode) {
                OsdMode.Rows -> 290.dp
                OsdMode.Controls -> 150.dp
                OsdMode.SeekHud -> 120.dp
                OsdMode.Hidden -> SafeV
            }
            SkipMarkerButton(
                label = skipLabel,
                onClick = callbacks::onSkipMarker,
                onFocusChange = { focused ->
                    state.isSkipPromptFocused = focused
                    state.focusZone =
                        if (focused) {
                            FocusZone.SkipMarker
                        } else if (state.focusZone == FocusZone.SkipMarker) {
                            FocusZone.Transport
                        } else {
                            state.focusZone
                        }
                },
                downFocus = if (state.mode == OsdMode.Controls) timelineFocus else null,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = SafeH, bottom = bottomOffset)
                    .focusRequester(skipFocus)
            )
            LaunchedEffect(skipLabel, state.focusRequest, state.focusToken, state.popover) {
                if (state.focusRequest == ControlFocusTarget.SkipMarker && state.popover == null) {
                    runCatching { skipFocus.requestFocus() }
                }
            }
        }

        AnimatedVisibility(
            visible = state.mode == OsdMode.SeekHud,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0f to QueuePilotTvColors.osdScrimClear,
                            1f to QueuePilotTvColors.osdScrim
                        )
                    )
                    .padding(start = SafeH, end = SafeH, top = 28.dp, bottom = SafeV)
            ) { PlayerTimeline(state, timelineFocus, isInteractive = false) }
        }

        AnimatedVisibility(
            visible = isControlsOrRows,
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(200)),
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
        ) { BottomCluster(state, callbacks, timelineFocus, transportFocusers) }

        val activePopover = state.popover
        if (isControlsOrRows && activePopover != null) {
            PlayerPopover(
                kind = activePopover,
                title = state.popoverTitle,
                choices = state.popoverChoices,
                onSelect = { index -> callbacks.onSelectPopoverChoice(activePopover, index) },
                onZoneFocus = { state.focusZone = FocusZone.Popover },
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = SafeH, bottom = 112.dp)
            )
        }
    }
}

@Composable
private fun TopBand(state: PlayerOsdState) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Row(
        Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0f to QueuePilotTvColors.osdScrim,
                    1f to QueuePilotTvColors.osdScrimClear
                )
            )
            .padding(start = SafeH, end = SafeH, top = SafeV, bottom = 28.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Column(Modifier.widthIn(max = 620.dp)) {
            if (state.kicker.isNotEmpty()) {
                Text(
                    state.kicker.uppercase(),
                    style = type.labelMedium,
                    color = colors.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
            }
            Text(
                state.title,
                style = type.headlineSmall,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (state.subtitleLine.isNotEmpty()) {
                Text(
                    state.subtitleLine,
                    style = type.bodyMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (state.statusText.isNotEmpty()) {
                Text(
                    state.statusText,
                    style = type.labelSmall,
                    color = QueuePilotTvColors.contentMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            if (state.clockText.isNotEmpty()) {
                Text(
                    state.clockText,
                    style = type.titleLarge,
                    color = colors.onBackground,
                    maxLines = 1
                )
            }
            if (state.endsAtText.isNotEmpty()) {
                Text(
                    state.endsAtText,
                    style = type.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun BottomCluster(
    state: PlayerOsdState,
    callbacks: PlayerOsdCallbacks,
    timelineFocus: FocusRequester,
    transportFocusers: TransportFocusers
) {
    val isRows = state.mode == OsdMode.Rows
    Column(
        Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0f to QueuePilotTvColors.osdScrimClear,
                    0.35f to QueuePilotTvColors.osdScrim.copy(alpha = 0.72f),
                    1f to QueuePilotTvColors.osdScrim
                )
            )
            .padding(top = 24.dp, bottom = if (isRows) 8.dp else 10.dp)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = SafeH)
                .onPreviewKeyEvent { event ->
                    if (!isRows &&
                        state.focusZone == FocusZone.Timeline &&
                        event.type == KeyEventType.KeyDown &&
                        event.key == Key.DirectionDown
                    ) {
                        val target =
                            transportFocusers.forTarget(state.lastTransportTarget)
                                ?: transportFocusers.playPause
                        runCatching { target.requestFocus() }
                        true
                    } else {
                        false
                    }
                }
        ) {
            PlayerTimeline(
                state,
                timelineFocus,
                isInteractive = !isRows && state.popover == null,
                onSeekTo = callbacks::onSeekTo
            )
        }
        if (isRows) {
            Spacer(Modifier.height(8.dp))
            PlayerRows(state, callbacks)
        } else {
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = SafeH)
                    .onPreviewKeyEvent { event ->
                        if (state.focusZone == FocusZone.Transport &&
                            state.popover == null &&
                            event.type == KeyEventType.KeyDown &&
                            event.key == Key.DirectionDown &&
                            state.hasRows
                        ) {
                            callbacks.onOpenRows()
                            true
                        } else {
                            false
                        }
                    }
            ) { PlayerFormatBar(state, callbacks, transportFocusers, timelineFocus) }
            Spacer(Modifier.height(6.dp))
            val hint = buildRowsHint(state)
            Box(Modifier.fillMaxWidth().height(16.dp), contentAlignment = Alignment.Center) {
                if (hint.isNotEmpty() && state.focusZone == FocusZone.Transport &&
                    state.popover == null
                ) {
                    Text(
                        hint,
                        style = MaterialTheme.typography.labelSmall,
                        color = QueuePilotTvColors.contentMuted,
                        maxLines = 1
                    )
                }
            }
        }
    }
    LaunchedEffect(state.mode, state.focusToken, state.popover) {
        if (state.mode != OsdMode.Controls || state.popover != null ||
            state.focusRequest == ControlFocusTarget.SkipMarker
        ) {
            return@LaunchedEffect
        }
        val requester = when (state.focusRequest) {
            ControlFocusTarget.Timeline -> timelineFocus
            else -> transportFocusers.forTarget(state.focusRequest) ?: transportFocusers.playPause
        }
        runCatching { requester.requestFocus() }
    }
}

@Composable
private fun SkipMarkerButton(
    label: String,
    onClick: () -> Unit,
    onFocusChange: (Boolean) -> Unit,
    downFocus: FocusRequester?,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val isFocused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(TvTheme.RADIUS_FULL.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(if (isFocused) QueuePilotTvColors.accentSolidHover else colors.primary)
            .border(
                BorderStroke(
                    if (isFocused) TvTheme.FOCUS_RING_WIDTH.dp else 1.dp,
                    if (isFocused) colors.border else colors.primary
                ),
                shape
            )
            .onFocusChanged { onFocusChange(it.isFocused) }
            .focusProperties {
                canFocus = true
                if (downFocus != null) down = downFocus
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .semantics { contentDescription = label }
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painterResource(R.drawable.lucide_chevrons_right),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = colors.onPrimary
        )
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.titleMedium, color = colors.onPrimary)
    }
}

private fun buildRowsHint(state: PlayerOsdState): String {
    val parts = buildList {
        if (state.chapters.isNotEmpty()) add("Chapters")
        if (state.upNext.isNotEmpty()) add("Up next")
        if (state.cast.isNotEmpty()) add("Cast")
    }
    return if (parts.isEmpty()) "" else "▾ " + parts.joinToString(" · ")
}
