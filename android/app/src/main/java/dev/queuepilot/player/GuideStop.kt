package dev.queuepilot.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text

/** After the last block: where the sitting stops, or that it keeps going. */
@Composable
internal fun GuideStop(row: GuideRow, endsAt: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val marker = GuideText.marker(row, endsAt)
    Row(
        modifier.semantics(mergeDescendants = true) {
            contentDescription = marker.title + ". " + marker.detail
        },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(colors.borderVariant))
        Spacer(Modifier.width(12.dp))
        Icon(
            painterResource(endIcon(row.end)),
            null,
            Modifier.size(20.dp),
            tint = colors.onBackground
        )
        Spacer(Modifier.width(8.dp))
        Column {
            Text(
                marker.title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                marker.detail,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun endIcon(end: GuideEnd): Int = when (end) {
    GuideEnd.LENGTH, GuideEnd.QUEUE -> R.drawable.lucide_circle_stop
    GuideEnd.MORE -> R.drawable.lucide_list_plus
    GuideEnd.INFINITE -> R.drawable.lucide_rotate_cw
}
