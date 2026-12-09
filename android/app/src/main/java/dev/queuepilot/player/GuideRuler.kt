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
 * drawn: one that an edge of the view would cut is left out.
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
    val reach = maxOf(state.viewport * 3, state.offset + state.viewport * 2)
    val first = (now / HALF_HOUR + 1) * HALF_HOUR
    val flags = state.rulerFlags(actions)
    val measurer = rememberTextMeasurer(cacheSize = TICK_CACHE)
    val density = LocalDensity.current
    val ticks = generateSequence(first) { it + HALF_HOUR }
        .takeWhile { GuideLayout.widthOf(it - now) < reach }
        // A half hour just after Now would sit under the Now mark, while Now is shown.
        .filter { state.offset > 0f || GuideLayout.widthOf(it - now) >= TICK_CLEAR }
        // Only a time in view can be whole, so only those are measured.
        .filter { GuideLayout.widthOf(it - now) in state.offset..(state.offset + state.viewport) }
        .filter { tick ->
            val label = measurer.measure(actions.clock(tick), type.bodyMedium).size.width
            val width = TICK_LEAD + with(density) { label.toDp().value }
            GuideLayout.isWhole(
                GuideLayout.widthOf(tick - now),
                width,
                state.offset,
                state.viewport
            )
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
            Box(Modifier.fillMaxWidth().height(GuideSize.FlagLane)) {
                GuideBedtimeFlags(flags, actions)
            }
            Box(Modifier.fillMaxWidth().weight(1f)) {
                // Now stays at the timeline's start, so a sideways scroll would cut it.
                if (state.offset <= 0f) {
                    Text(
                        "Now",
                        style = type.bodyMedium,
                        color = colors.onPrimary,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .background(colors.primary, RoundedCornerShape(TvTheme.RADIUS_FULL.dp))
                            .padding(horizontal = 12.dp, vertical = 4.dp)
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
private const val TICK_CLEAR = 72f

/** A half-hour tick's line and the gap after it, before its time. */
private const val TICK_LEAD = 9f

/** Enough measured times for every tick the ruler reaches. */
private const val TICK_CACHE = 32
