package dev.queuepilot.player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Up next: the items of a full queue that QueuePilot plays next, in play order.
 *
 * <p>The server marks each item of tonight's lineup with its {@code lineupIndex}, its place in the
 * engine's own lineup, shuffled or not. Up next is exactly those items, in that order. So a show
 * appears only as the episodes the lineup takes from it, never as its whole episode list, and an
 * item the lineup does not hold (watched, or later) is not shown. The engine leaves watched items
 * out of a lineup; one it does hold, such as a film a rewatch queue picks again, plays, so it is
 * shown. The server decides what the lineup holds; this class only orders what it sent.
 */
final class UpNext {
  private UpNext() {}

  /** One lineup item and the queue entry it belongs to, which a start or a mark names. */
  record Pick(JSONObject entry, JSONObject item) {}

  /** The lineup items in play order; an item with no lineup index is not in tonight's lineup. */
  static List<Pick> of(JSONObject full) {
    List<Pick> picks = new ArrayList<>();
    JSONArray entries = full.optJSONArray("entries");
    for (int e = 0; entries != null && e < entries.length(); e++) {
      JSONObject entry = entries.optJSONObject(e);
      JSONArray items = entry == null ? null : entry.optJSONArray("items");
      for (int i = 0; items != null && i < items.length(); i++) {
        JSONObject item = items.optJSONObject(i);
        if (item == null || item.isNull("lineupIndex") || !item.has("lineupIndex")) continue;
        picks.add(new Pick(entry, item));
      }
    }
    // A stable sort: two items with the same index keep the order the server listed them in.
    picks.sort(Comparator.comparingInt(pick -> pick.item().optInt("lineupIndex")));
    return picks;
  }

  /** What Up next says when nothing is lined up. */
  static String emptyNote(JSONObject full) {
    QueueDetail.Summary summary = QueueDetail.summarize(full);
    if (summary.items() == 0) return "This queue has no items yet.";
    // The server reports a queue that restarts when it runs out; its next start begins a new round.
    if (full.optBoolean("isRestartPending")) return "This queue is finished. Play queue starts it over.";
    if (summary.items() == summary.watched()) return "Every item in this queue is watched.";
    return "Nothing is lined up to play next. Show the whole queue to choose an item.";
  }

  /**
   * True when the page offers the whole queue: a Picks queue with any item. It is offered even
   * when Up next holds every item, because a shuffled show lists them in another order there,
   * under its own heading. A Rules queue (not {@code isWholeQueue}) has only its lineup.
   */
  static boolean hasWholeQueue(JSONObject full) {
    return full.optBoolean("isWholeQueue", true) && QueueDetail.summarize(full).items() > 0;
  }

  /**
   * The time Up next takes to play: what is left of an item in progress, and only the window of
   * an item that plays a section.
   */
  static long remainingMs(List<Pick> picks) {
    long total = 0;
    for (Pick pick : picks) total += remainingMs(pick.item());
    return total;
  }

  static long remainingMs(JSONObject item) {
    long duration = Math.max(0, item.optLong("durationMs", 0));
    // Playback starts at the window's start when it has one, else at the saved position, as the
    // server's plan does (resumeMs).
    long start = Math.max(0, item.optLong("offsetMs", 0)), end = duration;
    JSONObject section = item.optJSONObject("section");
    if (section != null) {
      if (!section.isNull("startMs")) start = Math.max(0, section.optLong("startMs"));
      if (!section.isNull("endMs")) end = Math.min(end, Math.max(0, section.optLong("endMs")));
    }
    return Math.max(0, end - start);
  }

  /** The note beside the Up next heading: "4 items · about 1 h 21 min · In play order". */
  static String note(List<Pick> picks, boolean isShuffled) {
    String line = QueueDetail.count(picks.size(), "item");
    long remaining = remainingMs(picks);
    if (remaining > 0) line += " · about " + QueueDetail.duration(remaining);
    return line + (isShuffled ? " · Random order" : " · In play order");
  }
}
