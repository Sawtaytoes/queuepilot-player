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
    val floorSp = DisplaySize.MINIMUM_TEXT_SP / DisplaySize.textScale(scale)
    fun style(sizeSp: Float, family: FontFamily) = TextStyle(
        fontFamily = family,
        fontWeight = FontWeight.Normal,
        fontSize = maxOf(floorSp, sizeSp).sp
    )
    return Typography(
        displayMedium = style(42f, medium),
        displaySmall = style(34f, medium),
        headlineSmall = style(23f, medium),
        titleLarge = style(17f, medium),
        titleMedium = style(15.5f, medium),
        bodyLarge = style(15f, regular),
        bodyMedium = style(13.8f, regular),
        labelLarge = style(15.5f, medium)
    )
}

/**
 * Charcuterie's tokens mapped onto every TV Material color role, so no role falls back to
 * Material's own palette. Tertiary roles use the neutral intent, error roles the danger intent,
 * and the inverse roles swap the page and its text.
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
        onTertiary = Color(TvTheme.SURFACE_BASE),
        tertiaryContainer = Color(TvTheme.NEUTRAL_SURFACE),
        onTertiaryContainer = Color(TvTheme.CONTENT_PRIMARY),
        background = Color(TvTheme.SURFACE_BASE),
        onBackground = Color(TvTheme.CONTENT_PRIMARY),
        surface = Color(TvTheme.SURFACE_RAISED),
        onSurface = Color(TvTheme.CONTENT_PRIMARY),
        surfaceVariant = Color(TvTheme.SURFACE_OVERLAY),
        onSurfaceVariant = Color(TvTheme.CONTENT_SECONDARY),
        surfaceTint = Color(TvTheme.SURFACE_OVERLAY),
        inverseSurface = Color(TvTheme.CONTENT_PRIMARY),
        inverseOnSurface = Color(TvTheme.SURFACE_BASE),
        error = Color(TvTheme.DANGER_SOLID),
        onError = Color(TvTheme.DANGER_ON_SOLID),
        errorContainer = Color(TvTheme.DANGER_SURFACE),
        onErrorContainer = Color(TvTheme.DANGER_CONTENT),
        border = Color(TvTheme.FOCUS_RING),
        borderVariant = Color(TvTheme.BORDER_DEFAULT),
        scrim = Color(TvTheme.SCRIM)
    )

/**
 * The colors the Material roles have no place for, from [TvTheme] like every other color. The
 * warning intent is the guide's bedtime: the flag on the ruler, the notches on a row, and
 * "Runs past bedtime" in the top area.
 */
internal object QueuePilotTvColors {
    val warning = Color(TvTheme.WARNING_SOLID)
    val onWarning = Color(TvTheme.WARNING_ON_SOLID)
    val warningContent = Color(TvTheme.WARNING_CONTENT)
}
