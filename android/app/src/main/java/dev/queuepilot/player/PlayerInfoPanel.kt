package dev.queuepilot.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import java.util.Locale

private val InfoShape = RoundedCornerShape(TvTheme.RADIUS_XL.dp)
private val PinShape = RoundedCornerShape(TvTheme.RADIUS_FULL.dp)

/**
 * Top-right playback Info panel (300 dp wide, `OSD_PANEL`) showing per-track and total bitrates,
 * 60 s sparklines for video and audio, network throughput, buffer ahead + Sustainability verdict,
 * rebuffers, dropped frames, fps, Direct play vs Converted status, and a Pin toggle.
 */
@Composable
internal fun PlayerInfoPanel(
    stats: PlayerStatsSnapshot,
    isPinned: Boolean,
    isInteractive: Boolean,
    onTogglePin: () -> Unit,
    pinFocus: FocusRequester,
    pinDownFocus: FocusRequester,
    onPinFocus: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Column(
        modifier
            .width(308.dp)
            .shadow(14.dp, InfoShape, clip = false)
            .clip(InfoShape)
            .background(QueuePilotTvColors.osdPanel)
            .border(BorderStroke(1.dp, QueuePilotTvColors.osdChipBorder), InfoShape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                if (stats.isConverted) "CONVERTED BY SERVER" else "DIRECT PLAY",
                style = type.labelMedium,
                color = colors.secondary,
                maxLines = 1
            )
            if (isInteractive) {
                PinButton(isPinned, onTogglePin, pinFocus, pinDownFocus, onPinFocus)
            } else if (isPinned) {
                Text("PINNED", style = type.labelSmall, color = colors.onSurfaceVariant)
            }
        }
        RateRow(
            label = "Video",
            summary = rateTriplet(stats.videoNowBps, stats.videoAvgBps, stats.videoStatedBps),
            series = stats.videoSeries,
            strokeColor = colors.secondary
        )
        RateRow(
            label = "Audio",
            summary = rateTriplet(stats.audioNowBps, stats.audioAvgBps, stats.audioStatedBps),
            series = stats.audioSeries,
            strokeColor = QueuePilotTvColors.audioSparkline
        )
        InfoLine(
            label = "Total",
            value = ratePair(stats.totalNowBps, stats.totalStatedBps, "now", "file"),
            valueColor = colors.onBackground
        )
        InfoLine(
            label = "Network",
            value = ratePair(stats.networkNowBps, stats.networkEstBps, "now", "est"),
            valueColor = colors.onSurfaceVariant
        )
        val bufferText =
            if (stats.bufferedSec.isNaN()) {
                "—"
            } else {
                String.format(Locale.ROOT, "%.0f s ahead", stats.bufferedSec)
            }
        val (verdictLabel, verdictColor) =
            when (stats.verdict) {
                Sustainability.SUSTAINABLE -> "Sustained" to colors.secondary
                Sustainability.MARGINAL -> "At risk" to QueuePilotTvColors.warningContent
                Sustainability.NOT_SUSTAINABLE -> "Falls behind" to colors.errorContainer
                Sustainability.UNKNOWN -> "" to colors.onSurfaceVariant
            }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Buffer", style = type.labelSmall, color = colors.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(bufferText, style = type.labelSmall, color = colors.onBackground)
                if (verdictLabel.isNotEmpty()) {
                    Text(verdictLabel, style = type.labelSmall, color = verdictColor)
                }
            }
        }
        val fpsText =
            if (stats.fps.isNaN()) "—" else String.format(Locale.ROOT, "%.1f fps", stats.fps)
        InfoLine(
            label = "Frames",
            value = "${stats.droppedFrames} dropped · ${stats.rebufferCount} rebuf · $fpsText",
            valueColor = colors.onSurfaceVariant
        )
    }
}

@Composable
private fun RateRow(label: String, summary: String, series: List<Float>, strokeColor: Color) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = type.labelSmall, color = colors.onSurfaceVariant)
            Text(summary, style = type.labelSmall, color = colors.onBackground, maxLines = 1)
        }
        Spacer(Modifier.width(8.dp))
        Sparkline(
            series = series,
            strokeColor = strokeColor,
            modifier = Modifier.width(104.dp).height(24.dp)
        )
    }
}

@Composable
private fun InfoLine(label: String, value: String, valueColor: Color) {
    val type = MaterialTheme.typography
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = type.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = type.labelSmall, color = valueColor, maxLines = 1)
    }
}

@Composable
private fun PinButton(
    isPinned: Boolean,
    onClick: () -> Unit,
    focus: FocusRequester,
    downFocus: FocusRequester,
    onFocus: (Boolean) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val isFocused by interaction.collectIsFocusedAsState()
    val bg =
        when {
            isFocused -> colors.inverseSurface
            isPinned -> colors.primaryContainer
            else -> QueuePilotTvColors.osdChip
        }
    val ink =
        when {
            isFocused -> colors.inverseOnSurface
            isPinned -> colors.secondary
            else -> colors.onSurfaceVariant
        }
    Text(
        if (isPinned) "Pinned" else "Pin",
        style = MaterialTheme.typography.labelSmall,
        color = ink,
        modifier = Modifier
            .focusRequester(focus)
            .focusProperties { down = downFocus }
            .onFocusChanged { onFocus(it.isFocused) }
            .clip(PinShape)
            .background(bg)
            .border(
                BorderStroke(
                    if (isFocused) 2.dp else 1.dp,
                    if (isFocused) colors.border else QueuePilotTvColors.osdChipBorder
                ),
                PinShape
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .semantics {
                contentDescription = if (isPinned) "Unpin playback info" else "Pin playback info"
            }
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

@Composable
private fun Sparkline(series: List<Float>, strokeColor: Color, modifier: Modifier = Modifier) {
    val trackColor = QueuePilotTvColors.trackRest
    Canvas(modifier) {
        val midY = size.height / 2f
        drawLine(
            color = trackColor,
            start = Offset(0f, size.height - 1f),
            end = Offset(size.width, size.height - 1f),
            strokeWidth = 1.dp.toPx()
        )
        val valid = series.filter { !it.isNaN() && it >= 0f }
        if (valid.size < 2) {
            drawLine(
                color = trackColor,
                start = Offset(0f, midY),
                end = Offset(size.width, midY),
                strokeWidth = 1.dp.toPx()
            )
            return@Canvas
        }
        val maxVal = maxOf(1f, valid.max())
        val step = size.width / maxOf(1, series.size - 1)
        val path = Path()
        var isStarted = false
        for (i in series.indices) {
            val v = series[i]
            if (v.isNaN() || v < 0f) {
                isStarted = false
                continue
            }
            val x = i * step
            val y =
                size.height - (v / maxVal).coerceIn(0f, 1f) * (size.height - 4.dp.toPx()) -
                    2.dp.toPx()
            if (!isStarted) {
                path.moveTo(x, y)
                isStarted = true
            } else {
                path.lineTo(x, y)
            }
        }
        drawPath(
            path = path,
            color = strokeColor,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}

private fun rateTriplet(nowBps: Long, avgBps: Long, statedBps: Long): String {
    val now = StreamFacts.formatRate(nowBps).ifEmpty { "—" }
    val avg = StreamFacts.formatRate(avgBps).ifEmpty { "—" }
    val stated = StreamFacts.formatRate(statedBps).ifEmpty { "—" }
    return "$now / $avg · $stated"
}

private fun ratePair(aBps: Long, bBps: Long, aLabel: String, bLabel: String): String {
    val a = StreamFacts.formatRate(aBps).ifEmpty { "—" }
    val b = StreamFacts.formatRate(bBps).ifEmpty { "—" }
    return "$a $aLabel · $b $bLabel"
}
