package dev.queuepilot.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text

/** The id the Everyone choice uses for focus; no QueuePilot person id is empty. */
private const val EVERYONE = ""

private val CardShape = RoundedCornerShape(TvTheme.RADIUS_XL.dp)

private data class ChoiceEntry(
    val id: String,
    val name: String,
    val isEveryone: Boolean,
    val isPicked: Boolean,
    val isDimmed: Boolean,
    val photo: ImageBitmap?
)

/**
 * Who's watching? A dedicated full-screen selector that scales large, easy-to-hit cards to fill
 * the screen for the number of people in the household. Enter picks or removes a person; Everyone
 * clears the people. Focus starts on the first picked choice (Everyone by default), Down reaches
 * the Show button, and Up returns to the card that had focus.
 */
@Composable
internal fun WhoIsWatchingScreen(
    state: WatchingState,
    onPick: (WatchingChoice) -> Unit,
    onShow: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val first = remember { FocusRequester() }
    val start =
        remember(state.people) {
            state.people.firstOrNull { state.choice.isPicked(it.id) }?.id ?: EVERYONE
        }
    var isOnEveryone by remember { mutableStateOf(false) }
    var hasFocus by remember { mutableStateOf(false) }
    val entries =
        buildList {
            add(ChoiceEntry(EVERYONE, "Everyone", true, state.choice.isEveryone, false, null))
            for (person in state.people) {
                val isPicked = state.choice.isPicked(person.id)
                add(
                    ChoiceEntry(
                        id = person.id,
                        name = person.name,
                        isEveryone = false,
                        isPicked = isPicked,
                        isDimmed = !state.choice.isEveryone && !isPicked,
                        photo = state.faces[person.id]
                    )
                )
            }
        }
    BoxWithConstraints(modifier.fillMaxSize().background(colors.background)) {
        val isCompact = maxHeight < 470.dp
        val padH = if (isCompact) 36.dp else 48.dp
        val padTop = if (isCompact) 18.dp else 28.dp
        val padBottom = if (isCompact) 18.dp else 28.dp
        Column(
            Modifier
                .onFocusChanged { hasFocus = it.hasFocus }
                .fillMaxSize()
                .padding(start = padH, end = padH, top = padTop, bottom = padBottom),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Header(state, isCompact)
            Spacer(Modifier.height(if (isCompact) 12.dp else 18.dp))
            ChoiceGrid(
                entries = entries,
                start = start,
                first = first,
                onEveryoneFocus = { isOnEveryone = it },
                isCompact = isCompact,
                onPick = { entry ->
                    if (entry.isEveryone) {
                        onPick(WatchingChoice.EVERYONE)
                    } else {
                        onPick(state.choice.toggle(entry.id))
                    }
                },
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
            Spacer(Modifier.height(if (isCompact) 10.dp else 14.dp))
            WatchingFooter(state, onShow, isCompact)
        }
    }
    LaunchedEffect(start) { if (!hasFocus || isOnEveryone) first.requestFocus() }
}

@Composable
private fun Header(state: WatchingState, isCompact: Boolean) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(Modifier.weight(1f)) {
            Image(
                painterResource(R.drawable.queuepilot_lockup),
                contentDescription = "QueuePilot",
                contentScale = ContentScale.FillHeight,
                modifier = Modifier.height(if (isCompact) 22.dp else 30.dp)
            )
            Spacer(Modifier.height(if (isCompact) 6.dp else 12.dp))
            Text(
                "Who's watching?",
                style = if (isCompact) type.headlineSmall else type.displaySmall,
                color = colors.onBackground,
                maxLines = 1,
                modifier = Modifier.semantics { heading() }
            )
        }
        Spacer(Modifier.width(16.dp))
        Column(horizontalAlignment = Alignment.End) {
            SummaryLine(state)
            if (!isCompact) {
                Text(
                    "Pick everyone on the couch, or Everyone.",
                    style = type.bodyMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun ChoiceGrid(
    entries: List<ChoiceEntry>,
    start: String,
    first: FocusRequester,
    onEveryoneFocus: (Boolean) -> Unit,
    isCompact: Boolean,
    onPick: (ChoiceEntry) -> Unit,
    modifier: Modifier = Modifier
) {
    val rowCount =
        when {
            entries.size <= 5 -> 1
            entries.size <= 10 -> 2
            else -> 3
        }
    val columns = (entries.size + rowCount - 1) / rowCount
    val rows = entries.chunked(columns)
    val gap = if (isCompact) 12.dp else 16.dp
    val isDense = rows.size >= 3 || isCompact
    val fontScale = maxOf(1f, LocalDensity.current.fontScale)
    BoxWithConstraints(modifier) {
        val cardWidth = (maxWidth - gap * (columns - 1)) / columns
        val cardHeight = (maxHeight - gap * (rows.size - 1)) / rows.size
        val cardPadV = if (isDense) 8.dp else 14.dp
        val nameGap = if (isDense) 6.dp else 10.dp
        // Always reserve space for the name line (including large system fonts) before sizing
        // the avatar, so names never disappear on 3-row households.
        val reservedNameHeight = (if (isDense) 28.dp else 38.dp) * fontScale
        val availableForFace = (cardHeight - cardPadV * 2 - nameGap - reservedNameHeight)
            .coerceAtLeast(36.dp)
        val faceSize = minOf(availableForFace, cardWidth * 0.44f).coerceIn(36.dp, 124.dp)
        Column(
            Modifier
                .fillMaxSize()
                .focusRestorer(first)
                .focusGroup(),
            verticalArrangement = Arrangement.spacedBy(gap)
        ) {
            for (row in rows) {
                Row(
                    Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(gap)
                ) {
                    for (entry in row) {
                        val everyoneMod = Modifier.onFocusChanged {
                            onEveryoneFocus(it.hasFocus)
                        }
                        val baseModifier =
                            when {
                                entry.isEveryone && start == EVERYONE ->
                                    everyoneMod.focusRequester(first)

                                entry.isEveryone -> everyoneMod

                                entry.id == start -> Modifier.focusRequester(first)

                                else -> Modifier
                            }
                        ChoiceCard(
                            entry = entry,
                            faceSize = faceSize,
                            cardPadV = cardPadV,
                            nameGap = nameGap,
                            isDense = isDense,
                            onClick = { onPick(entry) },
                            modifier = baseModifier.weight(1f).fillMaxHeight()
                        )
                    }
                    repeat(columns - row.size) {
                        Spacer(Modifier.weight(1f).fillMaxHeight())
                    }
                }
            }
        }
    }
}

/** One large tile: avatar, check badge when picked, and name. Focus lifts and rings the card. */
@Composable
private fun ChoiceCard(
    entry: ChoiceEntry,
    faceSize: Dp,
    cardPadV: Dp,
    nameGap: Dp,
    isDense: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val isFocused by interaction.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.05f else 1f,
        animationSpec = tween(120),
        label = "choiceScale"
    )
    val role = if (entry.isEveryone) Role.RadioButton else Role.Checkbox
    val borderColor =
        when {
            isFocused -> colors.border
            entry.isPicked -> colors.secondary
            else -> colors.borderVariant
        }
    val borderWidth = if (isFocused) {
        TvTheme.FOCUS_RING_WIDTH.dp
    } else if (entry.isPicked) {
        2.dp
    } else {
        1.dp
    }
    val surface =
        when {
            isFocused -> colors.surfaceVariant
            entry.isPicked -> colors.primaryContainer
            else -> colors.surface
        }
    val fade = if (entry.isDimmed && !isFocused) 0.55f else 1f
    Box(
        modifier
            .zIndex(if (isFocused) 1f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .shadow(if (isFocused) 16.dp else 0.dp, CardShape, clip = false)
            .clip(CardShape)
            .background(surface)
            .border(BorderStroke(borderWidth, borderColor), CardShape)
            .toggleable(
                value = entry.isPicked,
                interactionSource = interaction,
                indication = null,
                role = role,
                onValueChange = { onClick() }
            )
            .semantics(mergeDescendants = true) {
                contentDescription = entry.name
                stateDescription = if (entry.isPicked) "Selected" else "Not selected"
            }
            .padding(horizontal = 14.dp, vertical = cardPadV)
            .alpha(fade)
    ) {
        if (entry.isPicked) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .size(if (isDense) 24.dp else 30.dp)
                    .background(colors.primary, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painterResource(R.drawable.lucide_check),
                    null,
                    Modifier.size(if (isDense) 15.dp else 18.dp),
                    tint = colors.onPrimary
                )
            }
        }
        Column(
            Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            if (entry.isEveryone) {
                EveryoneFace(faceSize)
            } else {
                Face(entry.name, entry.photo, faceSize)
            }
            Spacer(Modifier.height(nameGap))
            Text(
                entry.name,
                style =
                    if (isDense) {
                        MaterialTheme.typography.titleLarge
                    } else {
                        MaterialTheme.typography.headlineSmall
                    },
                color = if (entry.isPicked ||
                    isFocused
                ) {
                    colors.onBackground
                } else {
                    colors.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}
