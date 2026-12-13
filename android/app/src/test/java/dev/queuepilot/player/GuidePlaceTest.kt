package dev.queuepilot.player

import androidx.compose.ui.unit.dp
import java.time.LocalTime
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where Home's focus goes when its content changes under it. Invented titles. */
class GuidePlaceTest {
    private fun card(key: String) =
        PlexCatalog.Entry.fromJson(JSONObject().put("key", key).put("title", key))

    private fun queue(id: String) =
        GuideQueue(id, "Movies", "Ada", listOf("ada"), "picks", "Ada", JSONObject())

    @Test
    fun aDrawingWithOnlyCardsStillHandsFocusToTheFirstRow() {
        val state = GuideState()
        state.continues = listOf(card("a"), card("b"))
        state.focus = GuideFocus.Watch
        state.reopened()
        assertFalse("No row came, and the viewer did not move", state.isPlaceKept)
        // When the first row arrives, the screen moves focus to it (GuideScreen's first rows).
        state.queues = listOf(queue("orbit"))
        assertEquals(GuideFocus.Block("orbit", 0), state.firstPlace())
    }

    @Test
    fun aViewerWhoMovedOrRowsAlreadyShownKeepThePlace() {
        val moved = GuideState()
        moved.isPlaceKept = true
        moved.reopened()
        assertTrue(moved.isPlaceKept)
        val withRows = GuideState()
        withRows.queues = listOf(queue("orbit"))
        withRows.reopened()
        assertTrue(withRows.isPlaceKept)
    }

    @Test
    fun aFocusedCardKeepsItsTitleWhenTheRowIsReordered() {
        val state = GuideState()
        state.continues = listOf(card("a"), card("b"), card("c"))
        state.focus = GuideFocus.Tile(1)
        state.isFocusPlaced = true
        val asked = state.focusAsked
        state.showContinues(listOf(card("c"), card("a"), card("b")))
        assertEquals(GuideFocus.Tile(2), state.focus)
        // The card's node moves with its title, so the real focus needs no new request.
        assertEquals(asked, state.focusAsked)
    }

    @Test
    fun focusNotPlacedYetIsAskedForAtTheCardsNewPlace() {
        val state = GuideState()
        state.continues = listOf(card("a"), card("b"))
        state.focus = GuideFocus.Tile(0)
        val asked = state.focusAsked
        state.showContinues(listOf(card("b"), card("a")))
        assertEquals(GuideFocus.Tile(1), state.focus)
        assertEquals(asked + 1, state.focusAsked)
    }

    @Test
    fun aTitleThatLeftTheRowOrFocusElsewhereLeavesThePlace() {
        val state = GuideState()
        state.continues = listOf(card("a"), card("b"))
        state.focus = GuideFocus.Tile(1)
        state.showContinues(listOf(card("c"), card("a")))
        assertEquals(GuideFocus.Tile(1), state.focus)
        state.focus = GuideFocus.Watch
        state.showContinues(listOf(card("a"), card("c")))
        assertEquals(GuideFocus.Watch, state.focus)
        assertEquals(listOf("a", "c"), state.continues?.map { it.key() })
    }

    @Test
    fun aCardWithoutAKeyIsKnownByItsPlace() {
        assertEquals("#3", card("").tileKey(3))
        assertEquals("/library/metadata/7", card("/library/metadata/7").tileKey(3))
    }

    @Test
    fun theFlagLaneTakesRoomOnlyWhenSomeoneHasABedtime() {
        // Without bedtimes the rows keep the lane's 28 dp, so moving to the last queue and back
        // scrolls them no more than before bedtimes existed.
        val state = GuideState()
        assertEquals(0.dp, state.flagLane)
        state.bedtimes = GuideBedtimes(listOf(GuideSleeper("ada", "Ada", LocalTime.of(20, 30))))
        assertEquals(GuideSize.FlagLane, state.flagLane)
    }
}
