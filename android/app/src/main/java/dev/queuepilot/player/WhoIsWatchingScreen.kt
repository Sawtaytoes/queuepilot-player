package dev.queuepilot.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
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
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import java.util.Locale

/** The id the Everyone choice uses for focus; no QueuePilot person id is empty. */
private const val EVERYONE = ""

/**
 * Who's watching? Everyone first, then each QueuePilot person. Enter picks or removes a person;
 * Everyone clears the people. The line under the faces is QueuePilot's count for the choice, and
 * the button goes to Home with it. Focus starts on the first picked choice (Everyone by default),
 * Down reaches the button, and Up returns to the face that had focus.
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
    // Focus starts on Everyone, which is always on screen, so focus can start before QueuePilot
    // answers. When the people arrive, it moves to the first one picked at that moment: a press
    // on Everyone before then keeps Everyone.
    val start =
        remember(state.people) {
            state.people.firstOrNull { state.choice.isPicked(it.id) }?.id ?: EVERYONE
        }
    // Read at once by onFocusChanged, so the start focus below never acts on a stale value.
    var isOnEveryone by remember { mutableStateOf(false) }
    var hasFocus by remember { mutableStateOf(false) }
    val everyoneFocus = Modifier.onFocusChanged { isOnEveryone = it.hasFocus }
    Box(modifier.fillMaxSize().background(colors.background)) {
        Text(
            "QueuePilot",
            style = MaterialTheme.typography.titleMedium,
            color = colors.onBackground,
            modifier = Modifier.padding(start = 40.dp, top = 28.dp)
        )
        Column(
            Modifier
                .onFocusChanged { hasFocus = it.hasFocus }
                .fillMaxSize()
                .padding(top = 64.dp, bottom = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                "Who's watching?",
                style = MaterialTheme.typography.displaySmall,
                color = colors.onBackground,
                modifier = Modifier.semantics { heading() }
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "Pick everyone on the couch, or Everyone. Home shows the queues that fit.",
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurfaceVariant
            )
            // The faces always show; the count and then the queue chips show only when they fit
            // whole, so the button stays on screen at 320 dpi and the largest Display size.
            WholeOrNone(
                main = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Spacer(Modifier.height(20.dp))
                        Row(
                            Modifier
                                .focusRestorer(first)
                                .focusGroup()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 40.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(18.dp)
                        ) {
                            Choice(
                                name = "Everyone",
                                isPicked = state.choice.isEveryone,
                                isDimmed = false,
                                role = Role.RadioButton,
                                onClick = { onPick(WatchingChoice.EVERYONE) },
                                modifier =
                                    if (start == EVERYONE) {
                                        everyoneFocus.focusRequester(first)
                                    } else {
                                        everyoneFocus
                                    }
                            ) { EveryoneFace() }
                            for (person in state.people) {
                                val isStart = person.id == start
                                val isPicked = state.choice.isPicked(person.id)
                                Choice(
                                    name = person.name,
                                    isPicked = isPicked,
                                    isDimmed = !state.choice.isEveryone && !isPicked,
                                    onClick = { onPick(state.choice.toggle(person.id)) },
                                    modifier =
                                        if (isStart) Modifier.focusRequester(first) else Modifier
                                ) { Face(person.name, state.faces[person.id], 74.dp) }
                            }
                        }
                    }
                },
                extras =
                    listOf<@Composable () -> Unit>(
                        {
                            Column {
                                Spacer(Modifier.height(20.dp))
                                SummaryLine(state)
                            }
                        },
                        { QueueChips(state) }
                    ),
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
            StatusNote(state)
            Spacer(Modifier.height(12.dp))
            val count = if (state.isUnavailable && state.queues == null) 0 else state.queues?.size
            Button(
                onClick = onShow,
                colors =
                    ButtonDefaults.colors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary,
                        focusedContainerColor = colors.primary,
                        focusedContentColor = colors.onPrimary
                    ),
                border = ButtonDefaults.border(
                    focusedBorder = Border(BorderStroke(3.dp, colors.border))
                )
            ) {
                Icon(
                    painterResource(R.drawable.lucide_chevron_right),
                    contentDescription = null,
                    Modifier.size(22.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    WatchingText.show(count, state.choice.isEveryone),
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
    // Focus starts on Everyone, and moves to a stored person once QueuePilot lists them, but
    // only while focus is still on Everyone or nowhere: a person who has moved keeps their place.
    LaunchedEffect(start) { if (!hasFocus || isOnEveryone) first.requestFocus() }
}

/** One choice: a face, a check when picked, and the name. Focus draws the ring and lifts it. */
@Composable
private fun Choice(
    name: String,
    isPicked: Boolean,
    isDimmed: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    role: Role = Role.Checkbox,
    face: @Composable () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val isFocused by interaction.collectIsFocusedAsState()
    // One node takes focus, the click, and the spoken state, so a screen reader and the checks
    // read "Selected" on the focused choice. toggleable() answers OK on the remote.
    val scale = if (isFocused) 1.08f else 1f
    Box(
        modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }.toggleable(
                value = isPicked,
                interactionSource = interaction,
                indication = null,
                role = role,
                onValueChange = { onClick() }
            ).semantics(mergeDescendants = true) {
                contentDescription = name
                stateDescription = if (isPicked) "Selected" else "Not selected"
            }
    ) {
        val fade = if (isDimmed && !isFocused) 0.55f else 1f
        Column(
            Modifier.width(112.dp).padding(vertical = 8.dp).alpha(fade),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box {
                val ring = if (isFocused) {
                    colors.border
                } else if (isPicked) {
                    colors.onBackground
                } else {
                    colors.background
                }
                Box(
                    Modifier.border(
                        BorderStroke(TvTheme.FOCUS_RING_WIDTH.dp, ring),
                        CircleShape
                    ).padding(5.dp)
                ) {
                    face()
                }
                if (isPicked) {
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .offset(x = 2.dp, y = 2.dp)
                            .size(30.dp)
                            .background(colors.primary, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painterResource(R.drawable.lucide_check),
                            null,
                            Modifier.size(18.dp),
                            tint = colors.onPrimary
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                name,
                style = MaterialTheme.typography.titleMedium,
                color = if (isPicked || isFocused) colors.onBackground else colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun EveryoneFace() {
    Box(
        Modifier.size(74.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painterResource(R.drawable.lucide_users),
            null,
            Modifier.size(40.dp),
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
            style = if (size >
                40.dp
            ) {
                MaterialTheme.typography.displaySmall
            } else {
                MaterialTheme.typography.bodyMedium
            },
            color = MaterialTheme.colorScheme.onBackground
        )
    }
}
