package dev.queuepilot.player

import androidx.compose.ui.semantics.SemanticsConfiguration
import androidx.compose.ui.semantics.SemanticsProperties
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CardSemanticsTest {
    /** Compose reports a merging node's description on an extra child, not on the node. */
    @Test
    fun aClickableCardSpeaksForItself() {
        val card = SemanticsConfiguration().apply { isMergingSemanticsOfDescendants = true }
        card.speakItself("Glass City, 2024")
        assertEquals(listOf("Glass City, 2024"), card[SemanticsProperties.ContentDescription])
        assertFalse(card.isMergingSemanticsOfDescendants)
    }
}
