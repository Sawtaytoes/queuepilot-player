package dev.queuepilot.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text

/** The left column: the queue's name, up to three faces, and who it is for. OK: its full queue. */
@Composable
internal fun GuideHead(
    queue: GuideQueue,
    state: GuideState,
    actions: GuideActions,
    focusers: GuideFocusers,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val place = GuideFocus.Head(queue.id)
    val focus = remember { mutableStateOf(false) }
    val isFocused by focus
    GuidePlaceEffect(place, focusers)
    val mark = QueuePilotTvColors.queue(queue.color)
    Column(
        modifier
            .padding(end = 10.dp)
            .guidePlace(place, state, focusers, focus) { actions.openQueue(queue.id) }
            .semantics(mergeDescendants = true) {
                contentDescription =
                    listOf(queue.title, queue.audience, queue.playsAs, "Up next")
                        .filter { it.isNotBlank() }
                        .joinToString(". ")
            }
            .clip(BlockShape)
            .background(
                if (isFocused) colors.surfaceVariant else colors.background.copy(alpha = 0f)
            )
            // The queue's own color, as the web app marks a queue.
            .drawBehind {
                drawRoundRect(
                    mark,
                    Offset(QUEUE_MARK_INSET.toPx(), QUEUE_MARK_TOP.toPx()),
                    Size(QUEUE_MARK_WIDTH.toPx(), size.height - QUEUE_MARK_TOP.toPx() * 2),
                    CornerRadius(QUEUE_MARK_WIDTH.toPx() / 2)
                )
            }
            .ring(isFocused, colors.border)
            .padding(start = 18.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            queue.title,
            style = type.titleLarge,
            color = colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            val people = remember(queue.people) { GuidePeople(queue.people) }
            if (people.ids.isNotEmpty()) {
                GuideFaces(people, state, 22.dp)
                Spacer(Modifier.width(8.dp))
            }
            Text(
                queue.shortAudience,
                style = type.bodyMedium,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** The bar in a queue's own color, at the left of its name. */
private val QUEUE_MARK_INSET = 6.dp
private val QUEUE_MARK_TOP = 12.dp
private val QUEUE_MARK_WIDTH = 4.dp
