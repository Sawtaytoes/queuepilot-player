package dev.queuepilot.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text

// The guide's bedtimes: a flag on the ruler, notches on a row, and a line in the top area. Each
// is drawn from `people[].bedtime` for the people being watched for, and none of them stops,
// delays, or locks anything.

/** The bedtime flags' lane above the ruler's times: none while nobody has a bedtime. */
internal val GuideState.flagLane: Dp
    get() = if (bedtimes.sleepers.isEmpty()) 0.dp else GuideSize.FlagLane

/** The people whose bedtimes Home shows: the people picked, or everyone when Everyone watches. */
internal fun GuideState.bedtimeIds(): Collection<String> =
    GuideBedtime.watched(watching, bedtimes.sleepers.map { it.id })

/** The ruler's flags, placed for the timeline's offset. Each is measured to its words. */
@Composable
internal fun GuideState.rulerFlags(actions: GuideActions): List<GuidePlacedFlag> {
    val flags = GuideBedtime.flags(bedtimes, bedtimeIds(), nowMs)
    if (flags.isEmpty()) return emptyList()
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.bodyMedium
    val density = LocalDensity.current
    val widths =
        flags.map { flag ->
            val text = measurer.measure(flag.label(actions::clock), style).size.width
            with(density) { text.toDp().value } + FLAG_CHROME
        }
    return GuideBedtime.place(flags, widths, nowMs, offset, viewport)
}

/** The amber flags on the ruler: "Bedtime 8:30 PM · Ada and Grace", moon first. */
@Composable
internal fun BoxScope.GuideBedtimeFlags(placed: List<GuidePlacedFlag>, actions: GuideActions) {
    for (each in placed) {
        Row(
            Modifier
                .align(Alignment.CenterStart)
                .offset(x = each.left.dp)
                // One node, the whole pill, so a check can see where the flag ends.
                .semantics(mergeDescendants = true) {}
                .width(each.width.dp)
                .background(QueuePilotTvColors.warning, RoundedCornerShape(TvTheme.RADIUS_FULL.dp))
                .padding(horizontal = FLAG_PAD.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painterResource(R.drawable.lucide_moon),
                null,
                Modifier.size(ICON.dp),
                tint = QueuePilotTvColors.onWarning
            )
            Spacer(Modifier.width(ICON_GAP.dp))
            Text(
                each.flag.label(actions::clock),
                style = MaterialTheme.typography.bodyMedium,
                color = QueuePilotTvColors.onWarning,
                maxLines = 1,
                overflow = TextOverflow.Clip
            )
        }
    }
}

/**
 * The amber notches on a row: one at its top edge and one at its bottom edge at each bedtime of
 * the row's people who are being watched for. They are short enough to stay clear of a block's
 * words. On the focused block they start inside its ring, so the ring stays whole, and one at a
 * side of the ring moves just clear of it (GuideBedtime.notch). With focus on the rail, no ring
 * is drawn, so the notches are whole again.
 */
@Composable
internal fun BoxScope.GuideBedtimeNotches(
    queue: GuideQueue,
    state: GuideState,
    scroll: GuideScroll
) {
    val now = state.nowMs
    // The focused place's ring on this row: a block's, or a message cell's across the timeline.
    val focused = (state.focus as? GuideFocus.Block)?.takeIf { state.hasFocus }
    val ring =
        focused?.takeIf { it.id == queue.id }?.let { place ->
            val block = state.plan(queue.id)?.blocks?.getOrNull(place.index)
            if (block != null) {
                block.x0..(block.x1 - GuideLayout.GAP)
            } else {
                // GuideMessage fills the timeline less the gap at its right end.
                state.offset..(state.offset + state.viewport - GuideLayout.GAP)
            }
        }
    for (flag in GuideBedtime.forRow(state.bedtimes, state.bedtimeIds(), queue.people, now)) {
        val at = GuideLayout.widthOf(flag.atMs - now)
        if (at < state.offset || at > state.offset + state.viewport) continue
        val (x, inset) =
            GuideBedtime.notch(
                at,
                ring,
                TvTheme.FOCUS_RING_WIDTH.toFloat(),
                BLOCK_CORNER,
                NOTCH_WIDTH,
                state.offset..(state.offset + state.viewport)
            ) ?: continue
        Box(
            Modifier
                .fillMaxHeight()
                .width(NOTCH_WIDTH.dp)
                .offset(x = (x - NOTCH_WIDTH / 2).dp)
                .graphicsLayer { translationX = -scroll.value.dp.toPx() }
                .semantics { contentDescription = "Bedtime, ${flag.who}" }
        ) {
            // Inside a ring the notch is shorter, so it still ends NOTCH_HEIGHT from the edge.
            val notch = Modifier.width(NOTCH_WIDTH.dp).height((NOTCH_HEIGHT - inset).dp)
            Box(
                notch.align(Alignment.TopStart).offset(y = inset.dp)
                    .background(QueuePilotTvColors.warning)
            )
            Box(
                notch.align(Alignment.BottomStart).offset(y = -inset.dp)
                    .background(QueuePilotTvColors.warning)
            )
        }
    }
}

/**
 * The top area's bedtime words for the shown title, after its times: "Runs 1 h 31 min past Ada's
 * bedtime" in amber with a moon, or "Done 1 h 9 min before Ada's bedtime". Nothing when none of
 * the row's people being watched for has a bedtime tonight.
 */
@Composable
internal fun RowScope.GuideBedtimeFitText(shown: GuideShown, state: GuideState) {
    val flag =
        GuideBedtime.forRow(state.bedtimes, state.bedtimeIds(), shown.queue.people, state.nowMs)
            .firstOrNull() ?: return
    val fit = GuideBedtime.fit(shown.block.endMs, flag)
    val color =
        if (fit.isLate) QueuePilotTvColors.warningContent else MaterialTheme.colorScheme.primary
    Spacer(Modifier.width(10.dp))
    if (fit.isLate) {
        Icon(painterResource(R.drawable.lucide_moon), null, Modifier.size(18.dp), tint = color)
        Spacer(Modifier.width(6.dp))
    }
    Text(
        fit.text,
        style = MaterialTheme.typography.titleMedium,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f, fill = false)
    )
}

private const val ICON = 16f
private const val ICON_GAP = 6f
private const val FLAG_PAD = 12f

/** A flag's width beyond its words: the padding at both ends, the moon, and the gap after it. */
private const val FLAG_CHROME = FLAG_PAD * 2 + ICON + ICON_GAP + 2f
private const val NOTCH_WIDTH = 3f

/** A three-line block's last line ends 8 dp above the row's edge; a notch stays inside that. */
private const val NOTCH_HEIGHT = 6f
