package dev.queuepilot.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import java.util.Locale

private val CardShape = RoundedCornerShape(TvTheme.RADIUS_MD.dp)
private val BadgeShape = RoundedCornerShape(TvTheme.RADIUS_SM.dp)
private val ChapterWidth = 144.dp
private val ChapterHeight = 81.dp
private val UpNextWidth = 160.dp
private val UpNextHeight = 90.dp
private val CastSize = 64.dp

/** Chapter card with artwork -> BIF frame -> number fallback, NOW chip, and chapter progress. */
@Composable
internal fun ChapterRowCard(
    chapter: PlayerChapterItem,
    isCurrent: Boolean,
    progress: Float,
    callbacks: PlayerOsdCallbacks,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val interaction = remember { MutableInteractionSource() }
    val isFocused by interaction.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.08f else 1f,
        animationSpec = tween(120),
        label = "chapterScale"
    )
    var image by remember(chapter.thumb, chapter.startMs) { mutableStateOf<ImageBitmap?>(null) }
    val density = LocalDensity.current
    val widthPx = with(density) { (ChapterWidth * 2).roundToPx() }
    val heightPx = with(density) { (ChapterHeight * 2).roundToPx() }
    LaunchedEffect(chapter.thumb, chapter.startMs) {
        if (chapter.thumb.isNotEmpty()) {
            callbacks.onLoadArtwork(chapter.thumb, widthPx, heightPx) { image = it }
        } else {
            callbacks.onLoadChapterBif(chapter.startMs) { image = it }
        }
    }
    Column(
        modifier
            .width(ChapterWidth)
            .zIndex(if (isFocused) 1f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                clip = false
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .semantics(mergeDescendants = true) {
                val nowSuffix = if (isCurrent) ", playing now" else ""
                contentDescription =
                    "${chapter.title}, ${formatDurationClock(chapter.startMs)}$nowSuffix"
            }
    ) {
        Box(
            Modifier
                .size(ChapterWidth, ChapterHeight)
                .shadow(if (isFocused) 14.dp else 0.dp, CardShape, clip = false)
                .clip(CardShape)
                .background(colors.surfaceVariant)
                .border(
                    BorderStroke(
                        if (isFocused) TvTheme.FOCUS_RING_WIDTH.dp else 1.dp,
                        if (isFocused) colors.border else QueuePilotTvColors.osdChipBorder
                    ),
                    CardShape
                ),
            contentAlignment = Alignment.Center
        ) {
            val loaded = image
            if (loaded != null) {
                Image(
                    loaded,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Text(
                    chapter.index.toString(),
                    style = type.headlineSmall,
                    color = colors.onSurfaceVariant
                )
            }
            if (isCurrent) {
                Text(
                    "NOW",
                    style = type.labelMedium,
                    color = colors.onPrimary,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .background(colors.primary, BadgeShape)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
                if (progress > 0f) {
                    Box(
                        Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth(progress.coerceIn(0f, 1f))
                            .height(3.dp)
                            .background(colors.secondary)
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            chapter.title,
            style = type.labelSmall,
            color = if (isFocused || isCurrent) colors.onBackground else colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            formatDurationClock(chapter.startMs),
            style = type.labelSmall,
            color = QueuePilotTvColors.contentMuted,
            maxLines = 1
        )
    }
}

/** Up next card in the queue row below Chapters, showing projected start time and duration. */
@Composable
internal fun UpNextRowCard(
    item: PlayerUpNextItem,
    callbacks: PlayerOsdCallbacks,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val interaction = remember { MutableInteractionSource() }
    val isFocused by interaction.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.08f else 1f,
        animationSpec = tween(120),
        label = "upNextScale"
    )
    var image by remember(item.thumb) { mutableStateOf<ImageBitmap?>(null) }
    val density = LocalDensity.current
    val widthPx = with(density) { (UpNextWidth * 2).roundToPx() }
    val heightPx = with(density) { (UpNextHeight * 2).roundToPx() }
    LaunchedEffect(item.thumb) {
        if (item.thumb.isNotEmpty()) {
            callbacks.onLoadArtwork(item.thumb, widthPx, heightPx) { image = it }
        }
    }
    val startClock = callbacks.formatClock(item.projectedStartMs)
    val lengthText = if (item.durationMs > 0L) "${maxOf(1L, item.durationMs / 60_000L)} min" else ""
    Column(
        modifier
            .width(UpNextWidth)
            .zIndex(if (isFocused) 1f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                clip = false
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .semantics(mergeDescendants = true) {
                val lead = if (item.isFirst) "Up next, " else ""
                contentDescription = "$lead${item.title}, $startClock"
            }
    ) {
        Box(
            Modifier
                .size(UpNextWidth, UpNextHeight)
                .shadow(if (isFocused) 14.dp else 0.dp, CardShape, clip = false)
                .clip(CardShape)
                .background(colors.surfaceVariant)
                .border(
                    BorderStroke(
                        if (isFocused) TvTheme.FOCUS_RING_WIDTH.dp else 1.dp,
                        if (isFocused) colors.border else QueuePilotTvColors.osdChipBorder
                    ),
                    CardShape
                )
        ) {
            val loaded = image
            if (loaded != null) {
                Image(
                    loaded,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    alignment = UpperThird
                )
            }
            if (item.isFirst) {
                Text(
                    "UP NEXT",
                    style = type.labelMedium,
                    color = colors.onPrimary,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .background(colors.primary, BadgeShape)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            item.title,
            style = type.labelSmall,
            color = if (isFocused) colors.onBackground else colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        androidx.compose.foundation.layout.Row {
            Text(
                startClock,
                style = type.labelSmall,
                color = colors.secondary,
                maxLines = 1
            )
            if (lengthText.isNotEmpty()) {
                Text(
                    " · $lengthText",
                    style = type.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

/** Cast & X-Ray portrait card: 64 dp circular face, name, and role. */
@Composable
internal fun CastRowCard(
    person: PlayerCastItem,
    callbacks: PlayerOsdCallbacks,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val interaction = remember { MutableInteractionSource() }
    val isFocused by interaction.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.12f else 1f,
        animationSpec = tween(120),
        label = "castScale"
    )
    var photo by remember(person.thumb) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(person.thumb) {
        if (person.thumb.isNotEmpty()) {
            callbacks.onLoadCastPhoto(person.thumb) { photo = it }
        }
    }
    Column(
        modifier
            .width(96.dp)
            .zIndex(if (isFocused) 1f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                clip = false
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .semantics(mergeDescendants = true) {
                contentDescription =
                    if (person.role.isNotEmpty()) "${person.name}, ${person.role}" else person.name
            },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier
                .size(CastSize)
                .border(
                    BorderStroke(
                        if (isFocused) TvTheme.FOCUS_RING_WIDTH.dp else 1.dp,
                        if (isFocused) colors.border else QueuePilotTvColors.osdChipBorder
                    ),
                    CircleShape
                )
                .padding(2.dp)
                .clip(CircleShape)
                .background(colors.secondaryContainer),
            contentAlignment = Alignment.Center
        ) {
            val loaded = photo
            if (loaded != null) {
                Image(
                    loaded,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    alignment = UpperThird
                )
            } else {
                Text(
                    person.name.take(1).uppercase(Locale.ROOT),
                    style = type.titleLarge,
                    color = colors.onBackground
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            person.name,
            style = type.labelSmall,
            color = if (isFocused) colors.onBackground else colors.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        if (person.role.isNotEmpty()) {
            Text(
                person.role,
                style = type.labelSmall,
                color = QueuePilotTvColors.contentMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}
