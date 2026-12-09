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
    val type = remember(context) { queuePilotType(context) }
    CompositionLocalProvider(
        LocalDensity provides Density(density.density * scale, density.fontScale)
    ) {
        MaterialTheme(colorScheme = queuePilotColors, typography = type, content = content)
    }
}

/**
 * The type ramp, in Charcuterie's font.sans, Outfit, at the View screens' sizes
 * ([TvUi.typeSize]). Each weight is the typeface the View screens draw ([TvTheme.regular] and
 * [TvTheme.medium]), read from the bundled variable font's named weights; Compose's own weight
 * setting left that font at its thinnest. Each role names the View size it copies: a 52 hero
 * title, a 26 section line, an 18 name or button, a 17 body line, and 16 for chips, the smallest
 * text a Compose screen draws. The guide Home adds an 80 title for the focused show or movie and
 * a 22 name on each guide block and queue.
 */
private fun queuePilotType(context: Context): Typography {
    val regular = FontFamily(Typeface(TvTheme.regular(context)))
    val medium = FontFamily(Typeface(TvTheme.medium(context)))
    fun style(size: Int, family: FontFamily) = TextStyle(
        fontFamily = family,
        fontWeight = FontWeight.Normal,
        fontSize = TvUi.typeSize(size).sp
    )
    return Typography(
        displayMedium = style(80, medium),
        displaySmall = style(52, medium),
        headlineSmall = style(26, medium),
        titleLarge = style(22, medium),
        titleMedium = style(18, medium),
        bodyLarge = style(17, regular),
        bodyMedium = style(16, regular),
        labelLarge = style(18, medium)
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
