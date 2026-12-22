package dev.queuepilot.player;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;
import org.junit.Test;

public class NativeQueueApiErrorBodyTest {
  /** An event for a server that does not mark its refusals. */
  private static final JSONObject OLDER = new JSONObject();

  @Test
  public void aJsonRefusalKeepsItsFields() throws Exception {
    assertTrue(NativeQueueApi.errorBody("{\"error\":\"x\",\"isLocked\":true}").optBoolean("isLocked"));
  }

  @Test
  public void aPlainTextOrEmptyRefusalHasNoBody() {
    // An older QueuePilot server answers an unknown route with "404 Not Found" as plain text.
    assertNull(NativeQueueApi.errorBody("404 Not Found"));
    assertNull(NativeQueueApi.errorBody(""));
    NativeQueueApi.Failure failure = new NativeQueueApi.Failure(404, "QueuePilot is unavailable", null);
    assertEquals(404, failure.status);
    assertFalse(failure.hasJsonBody);
    assertEquals(0, failure.body.length());
  }

  @Test
  public void onlyAQueuePilotRefusalRejectsAnOutboxSession() throws Exception {
    assertEquals(
        403,
        NativeQueueApi.outboxStatus(
            OLDER,
            new NativeQueueApi.Failure(
                403, "expired", new JSONObject().put("error", "This native session has expired"))));
    assertEquals(
        0,
        NativeQueueApi.outboxStatus(
            OLDER, new NativeQueueApi.Failure(404, "QueuePilot is unavailable", null)));
    assertEquals(0, NativeQueueApi.outboxStatus(OLDER, new java.io.IOException("reset")));
    // A proxy's JSON answer while a route is briefly unavailable.
    assertEquals(
        0,
        NativeQueueApi.outboxStatus(
            OLDER,
            new NativeQueueApi.Failure(404, "Not Found", new JSONObject().put("error", "Not Found"))));
    assertEquals(
        0,
        NativeQueueApi.outboxStatus(
            OLDER,
            new NativeQueueApi.Failure(403, "Forbidden", new JSONObject().put("message", "Forbidden"))));
  }

  @Test
  public void aServerThatMarksItsRefusalsIsToldFromAProxy() throws Exception {
    JSONObject record = new JSONObject().put(NativeQueueApi.HAS_REFUSAL, true);
    JSONObject refusal = new JSONObject().put("error", "expired").put("isSessionRefusal", true);
    NativeQueueApi.Failure servers = new NativeQueueApi.Failure(403, "expired", refusal);
    NativeQueueApi.Failure proxys =
        new NativeQueueApi.Failure(403, "Forbidden", new JSONObject().put("error", "Forbidden"));
    NativeQueueApi.Failure down =
        new NativeQueueApi.Failure(502, "down", new JSONObject().put("error", "down"));
    assertEquals(0, NativeQueueApi.outboxStatus(record, proxys));
    assertEquals(403, NativeQueueApi.outboxStatus(record, servers));
    assertEquals("a server error still counts", 502, NativeQueueApi.outboxStatus(record, down));
    assertEquals("an older server's stands", 403, NativeQueueApi.outboxStatus(OLDER, proxys));
  }

  @Test
  public void aProxys403ThenA200DeliversTheOriginalEvent() throws Exception {
    PendingEvents outbox = outboxWithOneEvent();
    List<String> delivered = new ArrayList<>();
    boolean[] isProxyUp = {true};
    PendingEvents.Transport server =
        record -> {
          if (isProxyUp[0])
            throw new NativeQueueApi.Failure(
                403, "Forbidden", new JSONObject().put("error", "Forbidden"));
          delivered.add(record.getJSONObject("event").getString("id"));
        };
    assertTrue(outbox.drain(server, NativeQueueApi::outboxStatus).isWaiting);
    assertEquals(0, outbox.failed().length());
    isProxyUp[0] = false;
    assertFalse(outbox.drain(server, NativeQueueApi::outboxStatus).isWaiting);
    assertEquals(List.of("event-s1-1"), delivered);
  }

  private static PendingEvents outboxWithOneEvent() throws Exception {
    PendingEvents outbox =
        new PendingEvents(
            new PendingEvents.Storage() {
              String json = "[]";

              @Override
              public String load() {
                return json;
              }

              @Override
              public void save(String json, boolean isDurable) {
                this.json = json;
              }
            },
            () -> 1_700_000_000_000L);
    outbox.add(
        new JSONObject()
            .put("origin", "https://queuepilot.example")
            .put("sessionId", "s1")
            .put("sessionKey", "key-s1")
            .put("profileProof", "p")
            .put(NativeQueueApi.HAS_REFUSAL, true)
            .put(
                "event",
                new JSONObject()
                    .put("id", "event-s1-1")
                    .put("sequence", 1)
                    .put("index", 0)
                    .put("state", "stopped")
                    .put("positionMs", 10_000L)
                    .put("durationMs", 1_200_000L)),
        true);
    return outbox;
  }

  @Test
  public void proxy404sThenA200DeliverTheOriginalEvent() throws Exception {
    PendingEvents outbox = outboxWithOneEvent();
    List<String> delivered = new ArrayList<>();
    boolean[] isProxyUp = {true};
    int[] attempts = {0};
    PendingEvents.Transport server =
        record -> {
          // A proxy answers in plain text while QueuePilot restarts.
          if (isProxyUp[0] && delivered.isEmpty() && attempts[0]++ == 0)
            throw new NativeQueueApi.Failure(404, "QueuePilot is unavailable", null);
          // A proxy that answers in JSON.
          if (isProxyUp[0])
            throw new NativeQueueApi.Failure(
                404, "Not Found", new JSONObject().put("error", "Not Found"));
          delivered.add(record.getJSONObject("event").getString("id"));
        };
    for (int drain = 0; drain < 2; drain++) {
      // A plain-text 404, then a JSON 404: neither sets the session aside.
      PendingEvents.Drained first = outbox.drain(server, NativeQueueApi::outboxStatus);
      assertTrue(first.isWaiting);
      assertFalse(first.isRejected);
      assertEquals(0, outbox.failed().length());
    }
    isProxyUp[0] = false;
    PendingEvents.Drained second = outbox.drain(server, NativeQueueApi::outboxStatus);
    assertFalse(second.isWaiting);
    assertEquals(List.of("event-s1-1"), delivered);
    assertEquals(0, outbox.failed().length());
  }
}
