package dev.queuepilot.bench.compose

import android.content.Context
import android.graphics.Typeface as AndroidTypeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Typeface
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import dev.queuepilot.bench.shared.Look
import dev.queuepilot.bench.shared.PosterLoader

object Palette {
    val background = Color(Look.BACKGROUND)
    val clear = background.copy(alpha = 0f)
    val ring = Color(Look.RING)
    val placeholder = Color(Look.PLACEHOLDER)
}

/** Outfit at the weights the app uses, read from the font file as the app's theme does. */
class Type(context: Context) {
    private val family = context.resources.getFont(R.font.outfit)
    private val regular = FontFamily(Typeface(AndroidTypeface.create(family, 400, false)))
    private val medium = FontFamily(Typeface(AndroidTypeface.create(family, 500, false)))
    val hero = TextStyle(Color(Look.TEXT), 34.sp, fontFamily = medium)
    val meta = TextStyle(Color(Look.MUTED), 15.sp, fontFamily = regular)
    val row = TextStyle(Color(Look.TEXT), 18.sp, fontFamily = medium)
    val title = TextStyle(Color(Look.TEXT), 14.sp, fontFamily = medium)
    val subtitle = TextStyle(Color(Look.MUTED), 12.sp, fontFamily = regular)
    val rail = TextStyle(Color(Look.MUTED), 14.sp, fontFamily = medium)
}

@Composable
fun Line(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    Text(text, modifier, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/**
 * The picture at [path], or null until it is decoded. A remembered picture is there at once.
 * With [isKept], the last picture stays until the next one is ready.
 */
@Composable
fun rememberPicture(path: String, width: Int, height: Int, isKept: Boolean = false): ImageBitmap? {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    var picture by remember(if (isKept) Unit else path) {
        mutableStateOf(PosterLoader.remembered(path)?.asImageBitmap())
    }
    DisposableEffect(path) {
        var isWanted = true
        PosterLoader.load(
            context,
            path,
            (width * density).toInt(),
            (height * density).toInt(),
            { isWanted },
            { picture = it.asImageBitmap() }
        )
        onDispose { isWanted = false }
    }
    return picture
}
