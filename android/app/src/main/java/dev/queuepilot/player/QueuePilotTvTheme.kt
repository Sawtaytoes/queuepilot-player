package dev.queuepilot.player

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.Typeface
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Typography
import androidx.tv.material3.darkColorScheme

/**
 * The QueuePilot look for screens written in Compose for TV. Every color comes from [TvTheme],
 * so a Compose screen and a View screen draw the same tokens; this file holds no color literal
 * of its own (`tools/theme_check.py` enforces that). Text is Outfit at the View screens' sizes.
 * [scale] is the viewer's Display size ([TvUi.scale]): every dp and sp in the screen is drawn
 * that much larger or smaller, as the View screens are.
 */
@Composable
fun QueuePilotTvTheme(scale: Float = 1f, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val context = LocalContext.current
    val safeScale = if (scale > 0f) scale else 1f
    val textRatio = DisplaySize.textScale(safeScale) / safeScale
    val type = remember(context, safeScale) { queuePilotType(context, safeScale) }
    CompositionLocalProvider(
        LocalDensity provides Density(density.density * safeScale, density.fontScale * textRatio)
    ) {
        MaterialTheme(colorScheme = queuePilotColors, typography = type, content = content)
    }
}

/**
 * The Compose TV type ramp, in Charcuterie's font.sans, Outfit, without double-shrinking through
 * [TvUi.typeSize]. Each weight is the typeface the View screens draw ([TvTheme.regular] and
 * [TvTheme.medium]), read from the bundled variable font's named weights; Compose's own weight
 * setting left that font at its thinnest. Text scales with [DisplaySize.textScale] (at least 80%)
 * and never drops below [DisplaySize.MINIMUM_TEXT_SP] (11 sp in unscaled device sp), so every
 * label stays readable on a 1080p canvas even at small manual Display sizes.
 */
private fun queuePilotType(context: Context, scale: Float): Typography {
    val regular = FontFamily(Typeface(TvTheme.regular(context)))
    val medium = FontFamily(Typeface(TvTheme.medium(context)))
    val semibold = FontFamily(Typeface(TvTheme.semibold(context)))
    val bold = FontFamily(Typeface(TvTheme.bold(context)))
    val floorSp = DisplaySize.MINIMUM_TEXT_SP / DisplaySize.textScale(scale)
    fun style(sizeSp: Float, family: FontFamily, spacingEm: Float = 0f) = TextStyle(
        fontFamily = family,
        fontWeight = FontWeight.Normal,
        fontSize = maxOf(floorSp, sizeSp).sp,
        letterSpacing = if (spacingEm == 0f) TextStyle.Default.letterSpacing else spacingEm.em
    )
    return Typography(
        displayMedium = style(42f, bold, -0.01f),
        displaySmall = style(34f, bold),
        headlineSmall = style(23f, semibold),
        titleLarge = style(17f, semibold),
        titleMedium = style(15.5f, semibold),
        bodyLarge = style(15f, regular),
        bodyMedium = style(14f, regular),
        labelLarge = style(15.5f, semibold),
        labelMedium = style(12f, semibold, 0.08f),
        labelSmall = style(12f, medium)
    )
}

/**
 * Charcuterie's tokens mapped onto every TV Material color role, shifted one step darker so TV
 * pages sit on `surface.sunken` with `surface.base` cards and `surface.raised` focus.
 * Tertiary roles use the neutral intent, error roles the danger intent, and inverse roles carry
 * crisp white focus surfaces over dark chrome.
 */
private val queuePilotColors =
    darkColorScheme(
        primary = Color(TvTheme.ACCENT_SOLID),
        onPrimary = Color(TvTheme.ACCENT_ON_SOLID),
        primaryContainer = Color(TvTheme.ACCENT_SURFACE),
        onPrimaryContainer = Color(TvTheme.ACCENT_CONTENT),
        inversePrimary = Color(TvTheme.ACCENT_BORDER),
        secondary = Color(TvTheme.ACCENT_CONTENT),
        onSecondary = Color(TvTheme.ACCENT_ON_SOLID),
        secondaryContainer = Color(TvTheme.NEUTRAL_SURFACE),
        onSecondaryContainer = Color(TvTheme.CONTENT_PRIMARY),
        tertiary = Color(TvTheme.CONTENT_SECONDARY),
        onTertiary = Color(TvTheme.SURFACE_SUNKEN),
        tertiaryContainer = Color(TvTheme.NEUTRAL_SURFACE),
        onTertiaryContainer = Color(TvTheme.CONTENT_PRIMARY),
        background = Color(TvTheme.SURFACE_SUNKEN),
        onBackground = Color(TvTheme.CONTENT_PRIMARY),
        surface = Color(TvTheme.SURFACE_BASE),
        onSurface = Color(TvTheme.CONTENT_PRIMARY),
        surfaceVariant = Color(TvTheme.SURFACE_RAISED),
        onSurfaceVariant = Color(TvTheme.CONTENT_SECONDARY),
        surfaceTint = Color(TvTheme.SURFACE_OVERLAY),
        inverseSurface = Color(TvTheme.SURFACE_INVERSE),
        inverseOnSurface = Color(TvTheme.SURFACE_SUNKEN),
        error = Color(TvTheme.DANGER_SOLID),
        onError = Color(TvTheme.DANGER_ON_SOLID),
        errorContainer = Color(TvTheme.DANGER_SURFACE),
        onErrorContainer = Color(TvTheme.DANGER_CONTENT),
        border = Color(TvTheme.FOCUS_RING),
        borderVariant = Color(TvTheme.BORDER_DEFAULT),
        scrim = Color(TvTheme.SCRIM)
    )

/**
 * The colors the Material roles have no place for, from [TvTheme] like every other color. Includes
 * warning (bedtimes), translucent OSD surfaces over video, and accent glow tokens.
 */
internal object QueuePilotTvColors {
    val warning = Color(TvTheme.WARNING_SOLID)
    val onWarning = Color(TvTheme.WARNING_ON_SOLID)
    val warningContent = Color(TvTheme.WARNING_CONTENT)
    val osdScrim = Color(TvTheme.OSD_SCRIM)
    val osdScrimClear = Color(TvTheme.OSD_SCRIM_CLEAR)
    val osdPanel = Color(TvTheme.OSD_PANEL)
    val osdChip = Color(TvTheme.OSD_CHIP)
    val osdChipBorder = Color(TvTheme.OSD_CHIP_BORDER)
    val trackRest = Color(TvTheme.TRACK_REST)
    val trackBuffered = Color(TvTheme.TRACK_BUFFERED)
    val accentGlow = Color(TvTheme.ACCENT_GLOW)
    val accentSolidHover = Color(TvTheme.ACCENT_SOLID_HOVER)
    val neutralBorder = Color(TvTheme.NEUTRAL_BORDER)
    val contentMuted = Color(TvTheme.CONTENT_MUTED)
    val audioSparkline = Color(TvTheme.AUDIO_SPARKLINE)
    val surfaceOverlay = Color(TvTheme.SURFACE_OVERLAY)

    /** A queue's own color, by its place among every queue. */
    fun queue(index: Int): Color = queues[index.mod(queues.size)]

    private val queues = TvTheme.QUEUE_COLORS.indices.map { Color(TvTheme.QUEUE_COLORS[it]) }
}

/** The colors of the app's View cards ([TvUi]) for the Compose cards that draw the same look. */
internal object ViewColors {
    val page = Color(TvTheme.SURFACE_SUNKEN)
    val panel = Color(TvTheme.SURFACE_BASE)
    val muted = Color(TvTheme.CONTENT_SECONDARY)
    val accent = Color(TvTheme.ACCENT_CONTENT)
    val white = Color(TvTheme.CONTENT_PRIMARY)
    val ring = Color(TvTheme.FOCUS_RING)
    val accentSurface = Color(TvTheme.ACCENT_SURFACE)
    val accentBorder = Color(TvTheme.ACCENT_BORDER)
    val accentSolid = Color(TvTheme.ACCENT_SOLID)
    val onAccent = Color(TvTheme.ACCENT_ON_SOLID)
    val neutral = Color(TvTheme.NEUTRAL_SURFACE)
    val border = Color(TvTheme.BORDER_DEFAULT)
    val artLabel = Color(TvTheme.ART_LABEL)

    /** A library's chip colors, by the number of its color. */
    val chipContent = TvTheme.CHIP_CONTENT.indices.map { Color(TvTheme.CHIP_CONTENT[it]) }
    val chipSurface = TvTheme.CHIP_SURFACE.indices.map { Color(TvTheme.CHIP_SURFACE[it]) }
    val chipBorder = TvTheme.CHIP_BORDER.indices.map { Color(TvTheme.CHIP_BORDER[it]) }
}
