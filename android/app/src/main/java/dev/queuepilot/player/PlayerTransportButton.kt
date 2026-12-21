package dev.queuepilot.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text

/** Share of a badged button's diameter that its rotate-arrow icon fills (35 dp at 44 dp). */
internal const val BADGE_ICON_FRACTION = 0.80f

/**
 * Numeral size as a share of the badged icon. Lucide's arrowhead reaches into the ring's upper
 * corner, so the numeral also moves down by [BADGE_DROP_FRACTION]. Measured against Outfit
 * SemiBold's outlines, every skip choice (5 to 60) then clears both the ring and the arrowhead by
 * at least 1.4 dp on both icons. The numeral is sized in dp from the icon, not in sp, so a larger
 * system font size or a smaller Display size cannot push it out across the arrow.
 */
internal const val BADGE_TEXT_FRACTION = 0.38f

/** How far the numeral sits below the ring's center, as a share of the icon. */
internal const val BADGE_DROP_FRACTION = 0.05f

/** Icon size of a transport button: a badged ring grows to hold its numeral. */
internal fun transportIconSize(size: Dp, hasBadge: Boolean): Dp = when {
    hasBadge -> size * BADGE_ICON_FRACTION
    size >= 50.dp -> 24.dp
    else -> 20.dp
}

/**
 * Round transport button of the player OSD. A non-empty [badge] (the skip seconds) is drawn as
 * part of the icon, inside the rotate arrow's ring, the way Plex draws its 10 and 30.
 */
@Composable
internal fun TransportCircleButton(
    icon: Int,
    badge: String,
    description: String,
    size: Dp,
    onClick: () -> Unit,
    onFocus: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val isFocused by interaction.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.08f else 1f,
        animationSpec = tween(120),
        label = "transportScale"
    )
    Box(
        modifier
            .size(size)
            .zIndex(if (isFocused) 1f else 0f)
            .onFocusChanged { if (it.isFocused) onFocus() }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(if (isFocused) colors.inverseSurface else QueuePilotTvColors.osdChip)
            .border(
                BorderStroke(
                    if (isFocused) TvTheme.FOCUS_RING_WIDTH.dp else 1.dp,
                    if (isFocused) colors.border else QueuePilotTvColors.osdChipBorder
                ),
                CircleShape
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        val ink = if (isFocused) colors.inverseOnSurface else colors.onBackground
        val iconSize = transportIconSize(size, badge.isNotEmpty())
        Icon(
            painterResource(icon),
            contentDescription = null,
            modifier = Modifier.size(iconSize),
            tint = ink
        )
        if (badge.isNotEmpty()) {
            val numeral = with(LocalDensity.current) { (iconSize * BADGE_TEXT_FRACTION).toSp() }
            Text(
                badge,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = MaterialTheme.typography.titleMedium.fontFamily,
                    fontSize = numeral,
                    lineHeight = numeral,
                    lineHeightStyle = LineHeightStyle(
                        alignment = LineHeightStyle.Alignment.Center,
                        trim = LineHeightStyle.Trim.Both
                    )
                ),
                color = ink,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.offset(y = iconSize * BADGE_DROP_FRACTION)
            )
        }
    }
}
