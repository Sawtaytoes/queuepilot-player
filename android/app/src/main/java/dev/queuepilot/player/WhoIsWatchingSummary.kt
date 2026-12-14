package dev.queuepilot.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import java.util.Locale

/** At most this many queues are named under the faces; the rest are counted. */
private const val NAMED_QUEUES = 9

/** How many queues fit. When QueuePilot could not be reached, [StatusNote] says so instead. */
@Composable
internal fun SummaryLine(state: WatchingState) {
    val queues = state.queues
    if (state.isUnavailable && queues == null) return
    Text(
        WatchingText.summary(queues?.size, state.choice.isEveryone, state.pickedNames()),
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onBackground
    )
}

/**
 * Why the queues are not live: QueuePilot could not be reached, or the queues are the TV's saved
 * copy (Home says the same words). It sits by the button, so it shows at every Display size.
 */
@Composable
internal fun StatusNote(state: WatchingState) {
    val note =
        when {
            state.isUnavailable && state.queues == null ->
                "QueuePilot couldn't be reached. Home still shows your library."

            state.isSaved && state.queues != null -> "Saved queues · reconnect to start playback"

            else -> return
        }
    Text(
        note,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/** The queues that fit, by name, with their people's faces. */
@Composable
internal fun QueueChips(state: WatchingState) {
    val queues = state.queues
    if (queues.isNullOrEmpty()) return
    FlowRow(
        Modifier.fillMaxWidth().padding(start = 120.dp, top = 16.dp, end = 120.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        for (queue in queues.take(NAMED_QUEUES)) {
            QueueChip(queue.title) {
                for (id in queue.people.take(3)) Face(state.nameOf(id), state.faces[id], 24.dp)
            }
        }
        if (queues.size > NAMED_QUEUES) QueueChip("+${queues.size - NAMED_QUEUES} more") {}
    }
}

/**
 * Places [main] at the top, then each of [extras] in order while it fits whole in the height left.
 * Nothing is cut in half: a TV has no way to scroll to a part that does not fit.
 */
@Composable
internal fun WholeOrNone(
    main: @Composable () -> Unit,
    extras: List<@Composable () -> Unit>,
    modifier: Modifier = Modifier
) {
    Layout(contents = listOf(main) + extras, modifier = modifier.clipToBounds()) {
            parts,
            constraints
        ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0, maxHeight = Constraints.Infinity)
        val measured = parts.map { part -> part.map { it.measure(loose) } }
        val width = constraints.maxWidth
        layout(width, constraints.maxHeight) {
            var y = 0
            for ((index, part) in measured.withIndex()) {
                val height = part.sumOf { it.height }
                if (index > 0 && y + height > constraints.maxHeight) break
                for (placeable in part) {
                    placeable.place((width - placeable.width) / 2, y)
                    y += placeable.height
                }
            }
        }
    }
}

@Composable
private fun QueueChip(title: String, faces: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .background(colors.secondaryContainer, RoundedCornerShape(TvTheme.RADIUS_FULL.dp))
            .border(
                BorderStroke(1.dp, colors.borderVariant),
                RoundedCornerShape(TvTheme.RADIUS_FULL.dp)
            )
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        faces()
        Spacer(Modifier.width(4.dp))
        Text(
            title,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onBackground,
            maxLines = 1
        )
    }
}

@Composable
internal fun EveryoneFace(size: Dp) {
    Box(
        Modifier
            .size(size)
            .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape)
            .border(BorderStroke(1.dp, MaterialTheme.colorScheme.borderVariant), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painterResource(R.drawable.lucide_users),
            null,
            Modifier.size(size * 0.52f),
            tint = MaterialTheme.colorScheme.onBackground
        )
    }
}

/** A person's photo, or their first letter on a disc when QueuePilot has no photo. */
@Composable
internal fun Face(name: String, photo: ImageBitmap?, size: Dp) {
    if (photo != null) {
        Image(
            photo,
            contentDescription = null,
            Modifier.size(size).clip(CircleShape),
            contentScale = ContentScale.Crop
        )
        return
    }
    Box(
        Modifier
            .size(size)
            .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape)
            .border(BorderStroke(1.dp, MaterialTheme.colorScheme.borderVariant), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            name.take(1).uppercase(Locale.ROOT),
            style =
                if (size > 40.dp) {
                    MaterialTheme.typography.displaySmall
                } else {
                    MaterialTheme.typography.bodyMedium
                },
            color = MaterialTheme.colorScheme.onBackground
        )
    }
}

@Composable
internal fun WatchingFooter(state: WatchingState, onShow: () -> Unit, isCompact: Boolean) {
    val colors = MaterialTheme.colorScheme
    val count = if (state.isUnavailable && state.queues == null) 0 else state.queues?.size
    val interaction = remember { MutableInteractionSource() }
    val isFocused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(TvTheme.RADIUS_FULL.dp)
    val labelStyle =
        MaterialTheme.typography.titleLarge.copy(
            platformStyle = PlatformTextStyle(includeFontPadding = false),
            lineHeightStyle =
                LineHeightStyle(
                    alignment = LineHeightStyle.Alignment.Center,
                    trim = LineHeightStyle.Trim.Both
                )
        )
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (isCompact) 6.dp else 10.dp)
    ) {
        StatusNote(state)
        Row(
            Modifier
                .height(if (isCompact) 48.dp else 54.dp)
                .graphicsLayer {
                    val s = if (isFocused) 1.05f else 1f
                    scaleX = s
                    scaleY = s
                }
                .clip(shape)
                .background(if (isFocused) QueuePilotTvColors.accentSolidHover else colors.primary)
                .border(
                    BorderStroke(
                        if (isFocused) TvTheme.FOCUS_RING_WIDTH.dp else 1.dp,
                        if (isFocused) colors.border else colors.primary
                    ),
                    shape
                )
                .focusProperties { canFocus = true }
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    role = Role.Button,
                    onClick = onShow
                )
                .padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
        ) {
            Icon(
                painterResource(R.drawable.lucide_chevron_right),
                contentDescription = null,
                Modifier.size(22.dp),
                tint = colors.onPrimary
            )
            Text(
                WatchingText.show(count, state.choice.isEveryone),
                style = labelStyle,
                color = colors.onPrimary,
                maxLines = 1
            )
        }
    }
}
