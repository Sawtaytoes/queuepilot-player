package dev.queuepilot.player

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp

/**
 * A title in a library's grid with [line] under its name, [width] dp wide: the same card as
 * [LibraryScreen.poster], which the rows of a few cards still use.
 */
@Composable
internal fun LibraryCard(
    entry: PlexCatalog.Entry,
    line: String,
    width: Int,
    art: CardArt,
    isFocused: () -> Boolean,
    modifier: Modifier = Modifier
) {
    PosterCard(width, isFocused, modifier) {
        if (entry.type() == "folder" || entry.type() == "library") {
            Box(
                Modifier.fillMaxWidth().height(150.dp).background(ViewColors.panel),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painterResource(
                        if (entry.type() == "folder") {
                            R.drawable.lucide_folder
                        } else {
                            R.drawable.lucide_library_big
                        }
                    ),
                    contentDescription = null,
                    modifier = Modifier.size(48.dp),
                    colorFilter = ColorFilter.tint(ViewColors.accent)
                )
            }
        } else {
            val height = (width * 3 / 2).dp
            CardPicture(
                art,
                entry.posterThumb(),
                POSTER_WIDTH,
                DpSize(posterWidth(width), height),
                Modifier.fillMaxWidth().height(height),
                ViewColors.panel
            )
        }
        Spacer(Modifier.height(10.dp))
        CardWords {
            ViewText(
                entry.primary(),
                16,
                ViewColors.white,
                isTitle = true,
                maxLines = 2,
                isSpoken = false
            )
            if (line.isNotEmpty()) {
                Spacer(Modifier.height(5.dp))
                ViewText(line, 12, ViewColors.muted, maxLines = 2, isSpoken = false)
            }
            val library = entry.facts()?.optString("libraryTitle").orEmpty()
            if (library.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                LibraryName(library, entry.facts().optInt("libraryColor"))
            }
        }
    }
}

/** A square-cornered card whose art meets the focus ring ([TvUi.padCard]). */
@Composable
internal fun PosterCard(
    width: Int,
    isFocused: () -> Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val ring = TvTheme.FOCUS_RING_WIDTH.dp
    Column(
        modifier
            .width(width.dp)
            .viewFocusable(ViewColors.page, 0.dp, isFocused)
            .padding(start = ring, top = ring, end = ring, bottom = 10.dp)
    ) { content() }
}

/** The column of [TvUi.cardText]: the words stay clear of the focus ring. */
@Composable
internal fun CardWords(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val inset = (TvTheme.CARD_TEXT_INSET - TvTheme.FOCUS_RING_WIDTH).dp
    Column(modifier.fillMaxWidth().padding(horizontal = inset)) { content() }
}

/** The chip of [LibraryChip]: a title's library in All Movies and Shows, in its own color. */
@Composable
private fun LibraryName(title: String, number: Int) {
    val color = number.mod(ViewColors.chipContent.size)
    ViewText(
        title,
        11,
        ViewColors.chipContent[color],
        Modifier
            .hairline(
                ViewColors.chipSurface[color],
                ViewColors.chipBorder[color],
                TvTheme.RADIUS_SM.dp
            )
            .padding(start = 7.dp, top = 2.dp, end = 7.dp, bottom = 3.dp),
        isTitle = true,
        maxLines = 1,
        isSpoken = false
    )
}

/** The width of the art on a [PosterCard] that is [card] dp wide: its focus ring is outside it. */
internal fun posterWidth(card: Int): Dp = (card - 2 * TvTheme.FOCUS_RING_WIDTH).dp

/** The width of a card's picture on the server, as the View cards ask for it. */
internal const val POSTER_WIDTH = 720
