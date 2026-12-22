package dev.queuepilot.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CardFocusTest {
    private val focus = CardFocus()

    private fun waitFor(id: Int) {
        focus.aim(id)
        focus.startWaiting()
    }

    @Test
    fun aKeyCountsFromTheCardThatFocusIsOnItsWayTo() {
        focus.gained(3)
        waitFor(103)
        focus.lost(3)
        // Neither card is drawn or focused now, and the column must not be lost.
        assertEquals(103, focus.start { false })
    }

    @Test
    fun aCardThatComposeFocusesMeanwhileDoesNotReplaceTheTarget() {
        waitFor(103)
        assertFalse(focus.gained(50))
        assertEquals(103, focus.target)
        assertEquals(50, focus.focused)
        focus.lost(50)
        assertTrue(focus.gained(103))
        assertEquals(103, focus.target)
    }

    @Test
    fun aTargetThatNeverComesGivesWayToTheFocusedCard() {
        waitFor(103)
        focus.gained(50)
        focus.giveUp()
        assertEquals(50, focus.target)
        assertFalse(focus.isWaiting)
    }

    @Test
    fun afterASwipeTheRemoteStartsFromTheScreen() {
        focus.gained(3)
        focus.lost(3)
        assertNull(focus.start { false })
        assertEquals(3, focus.start { it == 3 })
    }

    @Test
    fun losingAnotherCardKeepsTheFocus() {
        focus.gained(3)
        focus.gained(4)
        focus.lost(3)
        assertEquals(4, focus.focused)
    }

    @Test
    fun newCardsForgetATargetTheyDoNotHave() {
        waitFor(3)
        focus.keepIf { it == 3 }
        assertEquals(3, focus.target)
        assertTrue(focus.isWaiting)
        focus.keepIf { it > 100 }
        assertNull(focus.target)
        assertFalse(focus.isWaiting)
    }
}
