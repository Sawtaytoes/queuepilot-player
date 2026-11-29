package dev.queuepilot.player;

import static org.junit.Assert.*;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public class RemoteQueueStartTest {
  private static final String ACTION = RemoteQueueStart.ACTION;
  private static final String ENTRY = RemoteQueueStart.ENTRY;

  @Test
  public void aStartIntentNamesItsQueue() {
    assertEquals("ada_shows", RemoteQueueStart.queueIdOf(ACTION, ENTRY, "ada_shows", false));
    assertEquals("grace-2", RemoteQueueStart.queueIdOf(ACTION, ENTRY, "grace-2", false));
  }

  @Test
  public void anyOtherIntentStartsNothing() {
    assertNull(RemoteQueueStart.queueIdOf("android.intent.action.MAIN", ENTRY, "ada_shows", false));
    assertNull(RemoteQueueStart.queueIdOf(null, ENTRY, "ada_shows", false));
    assertNull(RemoteQueueStart.queueIdOf(ACTION, ENTRY, null, false));
  }

  @Test
  public void onlyTheProtectedEntryStartsAQueue() {
    // A start sent straight to the exported MainActivity, which any app may reach, is ignored.
    assertNull(
        RemoteQueueStart.queueIdOf(ACTION, "dev.queuepilot.player.MainActivity", "ada_shows", false));
    assertNull(RemoteQueueStart.queueIdOf(ACTION, null, "ada_shows", false));
  }

  @Test
  public void aTicketIsTheServersUuidOrNothing() {
    assertEquals(
        "6f1c8a52-0d0e-4a43-9a51-3b7c2f0e9d11",
        RemoteQueueStart.ticketOf("6f1c8a52-0d0e-4a43-9a51-3b7c2f0e9d11"));
    assertNull(RemoteQueueStart.ticketOf(null));
    assertNull(RemoteQueueStart.ticketOf(""));
    assertNull(RemoteQueueStart.ticketOf("6f1c8a52-0d0e-4a43-9a51-3b7c2f0e9d11&x=1"));
  }

  @Test
  public void reopeningFromRecentsDoesNotStartTheQueueAgain() {
    assertNull(RemoteQueueStart.queueIdOf(ACTION, ENTRY, "ada_shows", true));
  }

  @Test
  public void onlyARegistryIdIsAccepted() {
    assertNull(RemoteQueueStart.queueIdOf(ACTION, ENTRY, "", false));
    assertNull(RemoteQueueStart.queueIdOf(ACTION, ENTRY, "../sessions", false));
    assertNull(RemoteQueueStart.queueIdOf(ACTION, ENTRY, "ada shows", false));
    assertNull(RemoteQueueStart.queueIdOf(ACTION, ENTRY, "ada?x=1", false));
    assertNull(RemoteQueueStart.queueIdOf(ACTION, ENTRY, "a".repeat(129), false));
    assertEquals("a".repeat(128), RemoteQueueStart.queueIdOf(ACTION, ENTRY, "a".repeat(128), false));
  }

  @Test
  public void theCatalogEntryGivesTheQueueItsTitle() throws Exception {
    JSONObject catalog =
        new JSONObject()
            .put(
                "queues",
                new JSONArray()
                    .put(new JSONObject().put("id", "ada_shows").put("title", "Ada's Shows"))
                    .put(new JSONObject().put("id", "grace_movies").put("title", "Movies")));
    assertEquals(
        "Movies", RemoteQueueStart.catalogEntry(catalog, "grace_movies").getString("title"));
  }

  @Test
  public void aQueueTheCatalogLeavesOutStillStartsUnderItsId() throws Exception {
    JSONObject missing = RemoteQueueStart.catalogEntry(new JSONObject(), "old_tier");
    assertEquals("old_tier", missing.getString("id"));
    assertFalse(missing.has("title"));
    assertEquals("old_tier", RemoteQueueStart.catalogEntry(null, "old_tier").getString("id"));
  }

  @Test
  public void namesTheItemOnScreenOnlyForAPlanWithAnId() throws Exception {
    JSONObject onScreen = RemoteQueueStart.onScreen(new JSONObject().put("id", "s1"), 2);
    assertEquals("s1", onScreen.getString("sessionId"));
    assertEquals(2, onScreen.getInt("index"));
    assertNull(RemoteQueueStart.onScreen(null, 0));
    assertNull(RemoteQueueStart.onScreen(new JSONObject(), 0));
    assertNull(RemoteQueueStart.onScreen(new JSONObject().put("id", "s1"), -1));
  }
}
