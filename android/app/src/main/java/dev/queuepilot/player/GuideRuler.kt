package dev.queuepilot.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text

/**
 * The time ruler over the rows, scrolled with them: Now, then each half hour, and above the
 * times a lane for the bedtime flags, so a flag never covers a time. Every label is whole or not
 * drawn: one that an edge of the view would cut is left out. During a sideways scroll a label
 * shows only when it is whole where the scroll starts and where it ends, so it is whole all the
 * way; when the scroll stops, the labels whole there come in.
 */
@Composable
internal fun GuideRuler(
    state: GuideState,
    actions: GuideActions,
    scroll: GuideScroll,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val now = state.nowMs
    val target = state.offset
    val viewport = state.viewport
    // Where the scroll is coming from: read when it starts and when it stops, not every frame.
    val isMoving = scroll.isRunning
    val start = remember(target, isMoving) { Snapshot.withoutReadObservation { scroll.value } }
    val reach = maxOf(viewport * 3, maxOf(target, start) + viewport * 2)
    val first = (now / HALF_HOUR + 1) * HALF_HOUR
    val measurer = rememberTextMeasurer(cacheSize = TICK_CACHE)
    val density = LocalDensity.current
    fun widthOf(text: String) = with(density) {
        measurer.measure(text, type.bodyMedium).size.width.toDp().value
    }
    fun isWhole(left: Float, width: Float) = GuideLayout.isWhole(left, width, target, viewport) &&
        GuideLayout.isWhole(left, width, start, viewport)
    val flags = state.rulerFlags(actions).filter { isWhole(it.left, it.width) }
    // Now stays at the timeline's start, so it shows only while the timeline is there.
    val isNowShown = target <= 0f && start <= 0f
    // A half hour that close after Now would sit under the Now mark: the mark and some room.
    val nowClear = widthOf("Now") + NOW_PAD * 2 + NOW_ROOM
    val ticks = generateSequence(first) { it + HALF_HOUR }
        .takeWhile { GuideLayout.widthOf(it - now) < reach }
        .filter { !isNowShown || GuideLayout.widthOf(it - now) >= nowClear }
        // Only a time in view can be whole, so only those are measured.
        .filter { GuideLayout.widthOf(it - now) in target..(target + viewport) }
        .filter { tick ->
            isWhole(GuideLayout.widthOf(tick - now), TICK_LEAD + widthOf(actions.clock(tick)))
        }
        .toList()
    Box(modifier.clipToBounds()) {
        Column(
            Modifier
                .fillMaxHeight()
                .wrapContentWidth(Alignment.Start, unbounded = true)
                .width(reach.dp)
                .graphicsLayer { translationX = -scroll.value.dp.toPx() }
        ) {
            Box(Modifier.fillMaxWidth().height(state.flagLane)) {
                GuideBedtimeFlags(flags, actions)
            }
            Box(Modifier.fillMaxWidth().weight(1f)) {
                if (isNowShown) {
                    Text(
                        "Now",
                        style = type.labelMedium,
                        color = colors.onSecondary,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .background(
                                colors.secondary,
                                RoundedCornerShape(TvTheme.RADIUS_FULL.dp)
                            )
                            .padding(horizontal = NOW_PAD.dp, vertical = 4.dp)
                    )
                }
                for (tick in ticks) {
                    val x = GuideLayout.widthOf(tick - now)
                    Row(
                        Modifier.align(Alignment.CenterStart).offset(x = x.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.width(1.dp).height(18.dp).background(colors.borderVariant))
                        Spacer(Modifier.width((TICK_LEAD - 1f).dp))
                        Text(
                            actions.clock(tick),
                            style = type.bodyMedium,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

private const val HALF_HOUR = 30 * 60_000L

/** The Now mark's padding at each end, and the room kept after it before a half hour's line. */
private const val NOW_PAD = 12f
private const val NOW_ROOM = 18f

/** A half-hour tick's line and the gap after it, before its time. */
private const val TICK_LEAD = 9f

/** Enough measured times for every tick the ruler reaches. */
private const val TICK_CACHE = 32

/** The glowing Now line drawn across each row at the start of the timeline. */
@Composable
internal fun GuideNowLine(scroll: GuideScroll) {
    Box(
        Modifier
            .fillMaxHeight()
            .width(15.dp)
            .graphicsLayer { translationX = -scroll.value.dp.toPx() }
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .width(15.dp)
                .background(
                    androidx.compose.ui.graphics.Brush.horizontalGradient(
                        0f to QueuePilotTvColors.accentGlow,
                        1f to QueuePilotTvColors.accentGlow.copy(alpha = 0f)
                    )
                )
        )
        Box(
            Modifier
                .fillMaxHeight()
                .width(3.dp)
                .background(MaterialTheme.colorScheme.secondary)
        )
    }
}
