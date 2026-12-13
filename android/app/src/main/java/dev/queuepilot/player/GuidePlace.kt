package dev.queuepilot.player

// Where Home's focus goes when its content changes under it: Home drawn again, and a new
// Continue watching row.

/**
 * Home is drawn again. The place is kept when the viewer has moved, or when rows were already
 * on screen and so already placed focus. A drawing that had only Continue watching cards, with
 * focus on Watching because no row had come yet, still hands focus to the first row's first
 * block when that row arrives.
 */
internal fun GuideState.reopened() {
    isPlaceKept = isPlaceKept || queues.isNotEmpty()
}

/**
 * Shows the media server's new Continue watching cards. A focused card keeps its focus by its
 * title, not by its place, so a row that comes back in another order keeps focus on the same
 * title. A title that has left the row leaves the place where it was.
 */
internal fun GuideState.showContinues(entries: List<PlexCatalog.Entry>) {
    val at = focus as? GuideFocus.Tile
    val key = at?.let { continues?.getOrNull(it.index)?.key() }.orEmpty()
    continues = entries
    if (at == null || key.isEmpty()) return
    val moved = entries.take(GuideState.MAX_TILES).indexOfFirst { it.key() == key }
    if (moved < 0 || moved == at.index) return
    focus = GuideFocus.Tile(moved)
    // A focused card moves with its title (GuideContinue keys each card by it). Focus that is
    // not placed yet is asked for again, at the card's new place.
    if (!isFocusPlaced) focusAsked++
}

/** A Continue watching card's identity in the row: its title's key, else its place. */
internal fun PlexCatalog.Entry.tileKey(index: Int): String = key().ifEmpty { "#$index" }
