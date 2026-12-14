package dev.queuepilot.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text

private val PopoverShape = RoundedCornerShape(TvTheme.RADIUS_XL.dp)
private val RowShape = RoundedCornerShape(TvTheme.RADIUS_MD.dp)

/**
 * Right-aligned, bottom-anchored format picker (Audio, Subtitles, Video, Speed). Stays in the
 * right third of the screen (340 x 230 dp max) without dimming or covering the center of the
 * picture. Left/Right switches to the neighboring chip's popover; Back restores chip focus.
 */
@Composable
internal fun PlayerPopover(
    kind: PopoverKind,
    title: String,
    choices: List<PopoverChoice>,
    onSelect: (Int) -> Unit,
    onZoneFocus: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val firstFocus = remember(kind) { FocusRequester() }
    val selectedIndex = remember(kind, choices) {
        choices.indexOfFirst { it.isSelected }.coerceAtLeast(0)
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = selectedIndex)
    Column(
        modifier
            .width(340.dp)
            .heightIn(max = 240.dp)
            .shadow(16.dp, PopoverShape, clip = false)
            .clip(PopoverShape)
            .background(QueuePilotTvColors.osdPanel)
            .border(BorderStroke(1.dp, QueuePilotTvColors.osdChipBorder), PopoverShape)
            .focusGroup()
            .onFocusChanged { if (it.hasFocus) onZoneFocus() }
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                title.uppercase(),
                style = type.labelMedium,
                color = colors.secondary,
                maxLines = 1
            )
            Text(
                "◀ ▶ switch",
                style = type.labelSmall,
                color = QueuePilotTvColors.contentMuted,
                maxLines = 1
            )
        }
        Spacer(Modifier.height(4.dp))
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            itemsIndexed(choices, key = { idx, c -> "${c.id}-$idx" }) { index, choice ->
                PopoverRow(
                    choice = choice,
                    onClick = { onSelect(index) },
                    modifier =
                        if (index == selectedIndex) {
                            Modifier.focusRequester(firstFocus)
                        } else {
                            Modifier
                        }
                )
            }
        }
    }
    LaunchedEffect(kind, selectedIndex, choices.size) {
        if (choices.isNotEmpty()) {
            listState.scrollToItem(selectedIndex)
            try {
                firstFocus.requestFocus()
            } catch (_: IllegalStateException) {
            }
        }
    }
}

@Composable
private fun PopoverRow(choice: PopoverChoice, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val interaction = remember { MutableInteractionSource() }
    val isFocused by interaction.collectIsFocusedAsState()
    val bg = if (isFocused) colors.inverseSurface else colors.background.copy(alpha = 0f)
    val ink = if (isFocused) colors.inverseOnSurface else colors.onBackground
    val detailInk =
        if (isFocused) colors.inverseOnSurface.copy(alpha = 0.72f) else colors.onSurfaceVariant
    Row(
        modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(RowShape)
            .background(bg)
            .border(
                BorderStroke(
                    if (isFocused) 2.dp else 0.dp,
                    if (isFocused) colors.border else colors.background.copy(alpha = 0f)
                ),
                RowShape
            )
            .focusProperties { canFocus = true }
            .selectable(
                selected = choice.isSelected,
                interactionSource = interaction,
                indication = null,
                role = Role.RadioButton,
                onClick = onClick
            )
            .semantics {
                stateDescription = if (choice.isSelected) "Selected" else "Not selected"
                val extra = if (choice.detail.isNotEmpty()) ", ${choice.detail}" else ""
                contentDescription = "${choice.title}$extra"
            }
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
            if (choice.isSelected) {
                Icon(
                    painterResource(R.drawable.lucide_check),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = if (isFocused) colors.inverseOnSurface else colors.secondary
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            choice.title,
            style = type.bodyMedium,
            color = ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (choice.detail.isNotEmpty()) {
            Spacer(Modifier.width(8.dp))
            Text(
                choice.detail,
                style = type.labelSmall,
                color = detailInk,
                maxLines = 1
            )
        }
    }
}
