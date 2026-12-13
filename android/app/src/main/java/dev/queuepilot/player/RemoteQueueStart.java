package dev.queuepilot.player;

import android.content.Intent;
import java.util.Set;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * A queue started from outside the app: an NFC card, the chooser, or the remote. QueuePilot's
 * server sends {@link #ACTION} with the queue id over ADB, and nothing else. The app then starts
 * the queue exactly as a press on its queue card does, with its own household-device token, so a
 * queue locked on the TV still asks for the PIN here. Decision: the QueuePilot server's
 * 2026-11-28 record on card starts playing in QueuePilot TV.
 */
@androidx.media3.common.util.UnstableApi
final class RemoteQueueStart {
  static final String ACTION = "dev.queuepilot.player.action.START_QUEUE";
  static final String EXTRA_QUEUE_ID = "dev.queuepilot.player.extra.QUEUE_ID";
  /** The start's one-time ticket, sent back to the server with the native session. */
  static final String EXTRA_START_TICKET = "dev.queuepilot.player.extra.START_TICKET";
  private static final Pattern TICKET = Pattern.compile("[0-9a-f-]{36}");
  /**
   * The manifest's activity-alias that holds the start action. It requires DUMP, which only the
   * ADB shell and the system hold, so another app on the TV cannot start a queue. MainActivity
   * itself is exported for the launcher, so a start sent straight to it is ignored.
   */
  static final String ENTRY = "dev.queuepilot.player.TicketedRemoteStart";
  /** The ids the server sends: a QueuePilot registry id. Anything else is ignored. */
  private static final Pattern QUEUE_ID = Pattern.compile("[A-Za-z0-9_-]{1,128}");

  private final MainActivity host;

  RemoteQueueStart(MainActivity host) {
    this.host = host;
  }

  /**
   * The queue a start intent names, or null when it is not a valid start. {@code entry} is the
   * class name of the component the intent was sent to.
   */
  static String queueIdOf(String action, String entry, String queueId, boolean isFromHistory) {
    if (!ACTION.equals(action) || !ENTRY.equals(entry) || isFromHistory || queueId == null)
      return null;
    return QUEUE_ID.matcher(queueId).matches() ? queueId : null;
  }

  /** The queue a start intent names, or null for any other intent or one replayed from Recents. */
  static String queueIdOf(Intent intent) {
    if (intent == null) return null;
    return queueIdOf(
        intent.getAction(),
        intent.getComponent() == null ? null : intent.getComponent().getClassName(),
        intent.getStringExtra(EXTRA_QUEUE_ID),
        (intent.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0);
  }

  /**
   * Starts the queue {@code intent} names, if any, and marks the intent used so it never starts
   * again. Android hands the same intent back when it recreates the activity or reopens it from
   * Recents (which it marks as launched from history).
   */
  void handle(Intent intent) {
    String queueId = queueIdOf(intent);
    if (queueId == null) return;
    String ticket = ticketOf(intent.getStringExtra(EXTRA_START_TICKET));
    intent.setAction(Intent.ACTION_MAIN);
    intent.removeExtra(EXTRA_QUEUE_ID);
    intent.removeExtra(EXTRA_START_TICKET);
    // Without its ticket, a start could only go to /api/native/sessions, where a QueuePilot
    // server that did not send it would play its own queue of the same id. So it starts nothing.
    if (ticket == null) {
      android.util.Log.w(MainActivity.QUEUE_LOG, "Remote start without a ticket ignored");
      return;
    }
    start(queueId, ticket);
  }

  /** The ticket as the server writes it (a UUID), or null for a missing or malformed one. */
  static String ticketOf(String ticket) {
    return ticket != null && TICKET.matcher(ticket).matches() ? ticket : null;
  }

  private void start(String queueId, String ticket) {
    // The activity's identity tells the emulator check that a warm start reached the same one.
    android.util.Log.i(
        MainActivity.QUEUE_LOG,
        "Remote start for queue " + queueId + " in activity " + System.identityHashCode(host));
    if (host.profile == null) {
      host.message("Connect Plex", "Sign in with Plex before a card can start a queue.");
      return;
    }
    String origin = host.prefs().getString("queue-origin", "");
    if (origin.isEmpty()) {
      host.message("Connect QueuePilot", "Add the QueuePilot server in Settings first.");
      return;
    }
    // The item this TV last played, so a rewatch queue leaves it out. A start that replaces a
    // start still pending names the same item, because nothing has played since.
    JSONObject onScreen = host.lastShown;
    // The queue that is playing ends here, as it does when a person starts another queue.
    if (host.player != null) host.playbackReports.reportPlayback("stopped");
    host.advancing = true;
    host.nativePlan = null;
    host.home();
    // This start's number: a queue the person starts on the TV meanwhile takes a newer one, and
    // this start's catalog answer then starts nothing.
    int request = host.generation, attempt = ++host.queueStart;
    // Until the first item plays, leaving the app cancels the start (MainActivity.onStop).
    host.isStartingQueue = true;
    JSONObject known = host.knownQueues.get(queueId);
    if (known != null) {
      host.nativeQueuePlayback.startNativeQueue(known, null, ticket, onScreen);
      return;
    }
    // Home has not read the catalog yet. Its entry gives the player the queue's title; a queue
    // the catalog leaves out (a superseded tier) still plays, under its id.
    host.queueLoader.fetchQueues(
        origin,
        Set.of(),
        all -> {
          if (request != host.generation || attempt != host.queueStart) return;
          host.nativeQueuePlayback.startNativeQueue(catalogEntry(all, queueId), null, ticket, onScreen);
        },
        error -> {
          if (request != host.generation || attempt != host.queueStart) return;
          host.nativeQueuePlayback.startNativeQueue(catalogEntry(null, queueId), null, ticket, onScreen);
        });
  }

  /** {@code {sessionId, index}} of {@code plan}'s item {@code index}, or null without a plan id. */
  static JSONObject onScreen(JSONObject plan, int index) {
    String id = plan == null ? "" : plan.optString("id");
    if (id.isEmpty() || index < 0) return null;
    try {
      return new JSONObject().put("sessionId", id).put("index", index);
    } catch (org.json.JSONException impossible) {
      return null;
    }
  }

  /** The catalog's entry for {@code queueId}, or a bare {@code {id}} when it has none. */
  static JSONObject catalogEntry(JSONObject catalog, String queueId) {
    JSONArray queues = catalog == null ? null : catalog.optJSONArray("queues");
    for (int i = 0; queues != null && i < queues.length(); i++) {
      JSONObject queue = queues.optJSONObject(i);
      if (queue != null && queueId.equals(queue.optString("id"))) return queue;
    }
    try {
      return new JSONObject().put("id", queueId);
    } catch (org.json.JSONException impossible) {
      throw new IllegalStateException(impossible);
    }
  }
}
