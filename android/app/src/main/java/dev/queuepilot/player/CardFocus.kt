package dev.queuepilot.player

/**
 * Which card of a [LazyPage] has focus, and which one it is on its way to. A card far from the
 * screen is not drawn, so its focus follows some frames after the key press. Until then the next
 * key still counts from the [target], and a card that Compose focuses meanwhile does not replace it.
 */
internal class CardFocus {
    /** The card that has focus, or gets it once it is drawn or when focus returns to the cards. */
    var target: Int? = null
        private set

    /** The card with the real focus now. */
    var focused: Int? = null
        private set

    /** Whether [target] is still to be drawn before it can take focus. */
    var isWaiting = false
        private set

    fun aim(id: Int) {
        target = id
    }

    fun startWaiting() {
        isWaiting = true
    }

    /** The target has focus, or the viewer went elsewhere. */
    fun stopWaiting() {
        isWaiting = false
    }

    /** The target never came: the card that has focus is the target again. */
    fun giveUp() {
        isWaiting = false
        focused?.let { target = it }
    }

    /** Card [id] took focus. False when it only holds focus until the target is drawn. */
    fun gained(id: Int): Boolean {
        focused = id
        if (isWaiting && id != target) return false
        target = id
        return true
    }

    fun lost(id: Int) {
        if (focused == id) focused = null
    }

    /** The page has new cards: a target that is not among them is forgotten. */
    fun keepIf(isShown: (Int) -> Boolean) {
        if (target?.let(isShown) != false) return
        target = null
        isWaiting = false
    }

    /**
     * The card that an arrow key starts from, or null when the remote starts from what is on the
     * screen: after a tap or a swipe, the target can be far away and nothing has focus.
     */
    fun start(isDrawn: (Int) -> Boolean): Int? =
        target?.takeIf { isWaiting || focused != null || isDrawn(it) }
}
