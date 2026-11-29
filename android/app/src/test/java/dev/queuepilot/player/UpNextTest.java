package dev.queuepilot.player;

import static org.junit.Assert.*;

import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public class UpNextTest {
  private static JSONObject item(String key, String state, Integer lineupIndex) throws Exception {
    return new JSONObject()
        .put("ratingKey", key)
        .put("type", "episode")
        .put("state", state)
        .put("durationMs", 1_440_000)
        .put("offsetMs", state.equals("in_progress") ? 840_000 : 0)
        .put("lineupIndex", lineupIndex == null ? JSONObject.NULL : lineupIndex);
  }

  private static JSONObject entry(String key, JSONObject... items) throws Exception {
    JSONArray list = new JSONArray();
    for (JSONObject item : items) list.put(item);
    return new JSONObject().put("entryKey", key).put("items", list);
  }

  private static JSONObject full(boolean isShuffled, JSONObject... entries) throws Exception {
    JSONArray list = new JSONArray();
    for (JSONObject entry : entries) list.put(entry);
    return new JSONObject().put("isLineupShuffled", isShuffled).put("entries", list);
  }

  private static String keys(List<UpNext.Pick> picks) {
    StringBuilder out = new StringBuilder();
    for (UpNext.Pick pick : picks)
      out.append(out.length() == 0 ? "" : ",").append(pick.item().optString("ratingKey"));
    return out.toString();
  }

  @Test
  public void aShowAppearsOnlyAsTheEpisodesTheLineupTakesFromIt() throws Exception {
    JSONObject full =
        full(
            false,
            entry(
                "show-a",
                item("a1", "watched", null),
                item("a2", "in_progress", 0),
                item("a3", "unwatched", 1),
                item("a4", "unwatched", null),
                item("a5", "unwatched", null)),
            entry("show-b", item("b1", "unwatched", 2), item("b2", "unwatched", null)));
    List<UpNext.Pick> picks = UpNext.of(full);
    assertEquals("a2,a3,b1", keys(picks));
    assertEquals("show-a", picks.get(0).entry().optString("entryKey"));
    assertEquals("show-b", picks.get(2).entry().optString("entryKey"));
    assertTrue(UpNext.hasWholeQueue(full));
  }

  @Test
  public void aShuffledLineupKeepsTheEnginesOrderAcrossEntries() throws Exception {
    JSONObject full =
        full(
            true,
            entry("show-a", item("a1", "unwatched", 3), item("a2", "unwatched", 0)),
            entry("show-b", item("b1", "unwatched", 2)),
            entry("film", item("f1", "unwatched", 1)));
    assertEquals("a2,f1,b1,a1", keys(UpNext.of(full)));
  }

  @Test
  public void itemsWithoutALineupIndexAreLeftOutAndAWatchedLineupItemStays() throws Exception {
    JSONObject noIndex = new JSONObject().put("ratingKey", "x1").put("state", "unwatched");
    JSONObject full =
        full(
            false,
            entry(
                "show-a",
                item("a1", "watched", 0),
                item("a2", "unwatched", 1),
                noIndex));
    // The engine plays what its lineup holds, so a watched item in it (a rewatch pick) stays.
    assertEquals("a1,a2", keys(UpNext.of(full)));
  }

  @Test
  public void theWholeQueueIsOfferedWhenUpNextHoldsEveryItemInAnotherOrder() throws Exception {
    // A shuffled two-episode show: Up next plays E2 then E1, and the whole queue lists E1, E2.
    JSONObject full =
        full(true, entry("show-a", item("e1", "unwatched", 1), item("e2", "unwatched", 0)))
            .put("isWholeQueue", true);
    assertEquals("e2,e1", keys(UpNext.of(full)));
    assertTrue(UpNext.hasWholeQueue(full));
    full.put("isWholeQueue", false);
    assertFalse(UpNext.hasWholeQueue(full));
  }

  @Test
  public void anEmptyQueueHasNothingUpNextAndNoWholeQueue() throws Exception {
    JSONObject full = new JSONObject();
    assertTrue(UpNext.of(full).isEmpty());
    assertFalse(UpNext.hasWholeQueue(full));
  }

  @Test
  public void theNoteCountsWhatIsLeftToWatchAndNamesTheOrder() throws Exception {
    JSONObject full =
        full(
            false,
            entry("show-a", item("a1", "in_progress", 0), item("a2", "unwatched", 1)));
    List<UpNext.Pick> picks = UpNext.of(full);
    assertEquals(600_000 + 1_440_000, UpNext.remainingMs(picks));
    assertEquals("2 items · about 34 min · In play order", UpNext.note(picks, false));
    assertEquals("2 items · about 34 min · Random order", UpNext.note(picks, true));
  }

  @Test
  public void anEmptyUpNextSaysWhyAndWhenTheQueueStartsOver() throws Exception {
    assertEquals("This queue has no items yet.", UpNext.emptyNote(new JSONObject()));
    JSONObject full = full(false, entry("show-a", item("a1", "watched", null)));
    assertEquals("Every item in this queue is watched.", UpNext.emptyNote(full));
    full.put("isRestartPending", true);
    assertEquals("This queue is finished. Play queue starts it over.", UpNext.emptyNote(full));
    JSONObject later = full(false, entry("show-a", item("a1", "unwatched", null)));
    assertEquals(
        "Nothing is lined up to play next. Show the whole queue to choose an item.",
        UpNext.emptyNote(later));
  }

  @Test
  public void aSectionCountsOnlyItsWindow() throws Exception {
    JSONObject film =
        new JSONObject()
            .put("ratingKey", "f1")
            .put("type", "movie")
            .put("state", "unwatched")
            .put("durationMs", 3_600_000)
            .put("offsetMs", 0)
            .put("lineupIndex", 0)
            .put("section", new JSONObject().put("startMs", 2_470_000).put("endMs", 3_510_000));
    assertEquals(1_040_000, UpNext.remainingMs(film));
    film.put("section", new JSONObject().put("startMs", 2_470_000).put("endMs", JSONObject.NULL));
    assertEquals(1_130_000, UpNext.remainingMs(film));
    // A saved position inside the window does not move the start: playback begins at 41:10.
    film.put("offsetMs", 3_000_000);
    assertEquals(1_130_000, UpNext.remainingMs(film));
    // A window with only an end starts at the saved position.
    film.put("section", new JSONObject().put("startMs", JSONObject.NULL).put("endMs", 3_510_000));
    assertEquals(510_000, UpNext.remainingMs(film));
  }
}
