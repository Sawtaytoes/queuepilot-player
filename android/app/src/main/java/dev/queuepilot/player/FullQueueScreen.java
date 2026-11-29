package dev.queuepilot.player;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The queue page. It opens on Up next: tonight's lineup in play order, the items QueuePilot plays
 * next. One action shows the whole ordered queue instead, with the end of tonight's lineup marked.
 * Both use the layout the server chose from the content: a list for episodes, an artwork grid for
 * movies.
 */
@androidx.media3.common.util.UnstableApi
final class FullQueueScreen {
  private final MainActivity host;

  /** The queue whose page shows the whole queue rather than Up next; empty for none. */
  String wholeQueueSetId = "";

  FullQueueScreen(MainActivity host) {
    this.host = host;
  }

  /** Opens a queue's page on Up next. */
  void openFullQueue(JSONObject queue) {
    String id = queue.optString("id");
    host.knownQueues.put(id, queue);
    host.isWatchedShown = false;
    wholeQueueSetId = "";
    host.fullQueueFocus = "";
    host.navigate(new Screen("fullqueue", id, queue.optString("title", "Movies & Shows"), null));
  }

  /** A queue the catalog has not listed yet, known only by its id and title. */
  JSONObject queueFor(String setId, String title) {
    JSONObject known = host.knownQueues.get(setId);
    if (known != null) return known;
    JSONObject queue = new JSONObject();
    try {
      queue.put("id", setId).put("title", title);
    } catch (Exception ignored) {
    }
    return queue;
  }

  /**
   * Explains why a QueuePilot screen cannot load, with the one action that fixes it. Returns false
   * when the screen can load.
   */
  boolean needsQueueConnection(LinearLayout actions, String what) {
    if (host.profile != null && !host.prefs().getString("queue-origin", "").isEmpty()) return false;
    boolean isSignedOut = host.profile == null;
    host.status.setText(
        isSignedOut
            ? "Sign in to see " + what + "."
            : "Connect your QueuePilot server to see " + what + ".");
    Runnable fix = isSignedOut ? () -> host.navigate(new Screen("signin")) : host.settingsScreen::queueSetup;
    host.ui.action(
        actions,
        isSignedOut ? "Sign in" : "Connect QueuePilot",
        isSignedOut ? R.drawable.lucide_circle_user_round : R.drawable.lucide_list_video,
        fix,
        true);
    host.focusFirst(actions.getChildAt(0));
    return true;
  }

  void fullQueue(String setId, String title) {
    host.shell("Watching");
    JSONObject queue = queueFor(setId, title);
    String audience = queue.has("people") ? host.queueCards.queueAudience(queue) : "";
    host.heading(audience.isEmpty() ? "Queue" : "Queue · " + audience, title);
    host.status.setText("Loading the queue…");
    LinearLayout actions = host.ui.row();
    // As wide as its controls, so a weighted Continue shrinks only when they would not fit.
    host.content.addView(actions, new LinearLayout.LayoutParams(-2, -2));
    LinearLayout notes = host.ui.column();
    host.content.addView(notes);
    LinearLayout area = host.ui.column();
    host.content.addView(area);
    if (needsQueueConnection(actions, "this queue")) return;
    // No profile gate: the server reads every queue as the profile the queue plays as. A queue
    // locked on the TV answers 423 until the household TV PIN is entered.
    String origin = host.prefs().getString("queue-origin", "");
    int request = host.generation;
    host.network.execute(
        () -> {
          try {
            String proof = host.profileProof();
            JSONObject full =
                NativeQueueApi.request(
                    origin,
                    "/api/native/queues/" + PlexAccount.encode(setId) + "/full",
                    null,
                    "X-Plex-Profile-Token",
                    proof);
            host.runOnUiThread(
                () -> {
                  if (request == host.generation) drawFullQueue(full, queue, actions, notes, area);
                });
          } catch (Exception error) {
            host.runOnUiThread(
                () -> {
                  if (request != host.generation) return;
                  if (host.tvPinPanel.askPinIfLocked(error, () -> host.render(host.current))) {
                    host.status.setText("This queue is locked on the TV. Enter the TV PIN to open it.");
                    host.ui.action(
                        actions,
                        "Enter PIN",
                        R.drawable.lucide_lock,
                        () -> host.tvPinPanel.askTvPin(() -> host.render(host.current)),
                        true);
                    host.focusFirst(actions.getChildAt(0));
                    return;
                  }
                  host.status.setText("The queue couldn't load. " + error.getMessage());
                  host.ui.action(
                      actions, "Try again", R.drawable.lucide_rotate_cw, () -> host.render(host.current), true);
                  host.focusFirst(actions.getChildAt(0));
                });
          }
        });
  }

  private void drawFullQueue(
      JSONObject full,
      JSONObject queue,
      LinearLayout actions,
      LinearLayout notes,
      LinearLayout area) {
    drawFullQueue(full, queue, actions, notes, area, false);
  }

  /** Draws the page; after a switch between Up next and the whole queue, the switch keeps focus. */
  private void drawFullQueue(
      JSONObject full,
      JSONObject queue,
      LinearLayout actions,
      LinearLayout notes,
      LinearLayout area,
      boolean isSwitched) {
    QueueDetail.Summary summary = QueueDetail.summarize(full);
    String setId = queue.optString("id");
    List<UpNext.Pick> upNext = UpNext.of(full);
    // A Rules queue has only its lineup, so it has nothing to switch to.
    boolean hasWhole = UpNext.hasWholeQueue(full);
    boolean isWhole = hasWhole && wholeQueueSetId.equals(setId);
    notes.removeAllViews();
    TextView switcher = isSwitched ? (TextView) actions.findViewWithTag("whole-queue-switch") : null;
    View play;
    if (switcher != null) {
      // A switch keeps Continue and the switch itself in place, so the pointer and the focus stay
      // on it; only the controls after it change.
      while (actions.getChildCount() > 2) actions.removeViewAt(2);
      play = actions.getChildAt(0);
    } else {
      actions.removeAllViews();
      play = playButton(full, queue);
      // Continue gives up width first: its title ends in an ellipsis, and the switch and the
      // watched fold after it keep their whole labels at any Display size.
      actions.addView(play, new LinearLayout.LayoutParams(-2, -2, 1f));
      if (hasWhole) {
        switcher =
            host.ui.button(
                "",
                R.drawable.lucide_list_ordered,
                () -> {
                  wholeQueueSetId = wholeQueueSetId.equals(setId) ? "" : setId;
                  drawFullQueue(full, queue, actions, notes, area, true);
                  fadeIn(area);
                },
                false);
        switcher.setTag("whole-queue-switch");
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.leftMargin = host.dp(12);
        actions.addView(switcher, lp);
      }
    }
    if (switcher != null) switchLabel(switcher, isWhole, summary.items());
    host.status.setText(QueueDetail.summaryLine(summary));
    boolean isGrid = "grid".equals(full.optString("layout"));
    // Up next keeps the fold's space with an invisible fold, so the row has the same widths in
    // both views and the switch does not move when it is pressed.
    if (hasWhole && !isGrid && summary.watched() > 0) {
      TextView[] fold = new TextView[1];
      fold[0] =
          host.ui.button(
              "",
              () -> {
                host.isWatchedShown = !host.isWatchedShown;
                foldLabel(fold[0], summary.watched());
                host.fullQueueItems.drawFullQueueItems(full, queue, area);
                fadeIn(area);
              },
              false);
      foldLabel(fold[0], summary.watched());
      if (!isWhole) {
        fold[0].setVisibility(View.INVISIBLE);
        fold[0].setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
      }
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
      lp.leftMargin = host.dp(12);
      actions.addView(fold[0], lp);
    }
    host.ui.gap(notes, 16);
    LinearLayout chips = host.ui.row();
    chip(chips, "Watched · " + summary.watched(), R.drawable.lucide_circle_check);
    chip(chips, "Tonight · " + summary.lineup(), R.drawable.lucide_play);
    chip(
        chips,
        "Later · " + Math.max(0, summary.items() - summary.watched() - summary.lineup()),
        R.drawable.lucide_clock);
    notes.addView(chips);
    if (!full.optBoolean("isWholeQueue", true))
      note(notes, "A Rules queue has no stored order, so this is its current lineup.");
    String startReason = QueueDetail.startUnavailable(full);
    if (startReason != null) note(notes, startReason);
    if (isWhole && full.optBoolean("isTruncated"))
      note(notes, "Showing the first " + summary.items() + " items of a longer queue.");
    // The page opens at the viewer's place: the item chosen last, else the next item. Taking
    // focus from touch also scrolls it into view after a pointer tap.
    View target =
        isWhole
            ? host.fullQueueItems.drawFullQueueItems(full, queue, area)
            : host.fullQueueItems.drawUpNext(full, queue, upNext, area);
    // After a switch the switch never left the screen, so it keeps its focus.
    if (isSwitched && switcher != null) return;
    View focus = target == null ? play : target;
    focus.post(
        () -> {
          if (focus.isAttachedToWindow()) focus.requestFocusFromTouch();
        });
  }

  /** Continue: the queue's next item, or "Play queue" when the server named none. */
  private TextView playButton(JSONObject full, JSONObject queue) {
    JSONObject next = null;
    JSONArray entries = full.optJSONArray("entries");
    for (int e = 0; next == null && entries != null && e < entries.length(); e++) {
      JSONArray items = entries.optJSONObject(e).optJSONArray("items");
      for (int i = 0; next == null && items != null && i < items.length(); i++)
        if (items.optJSONObject(i).optBoolean("isNext")) next = items.optJSONObject(i);
    }
    String nextLabel =
        next == null
            ? ""
            : "episode".equals(next.optString("type"))
                ? EpisodeLabel.secondary(
                    "episode",
                    QueueDetail.season(next),
                    QueueDetail.episode(next),
                    QueueDetail.title(next))
                : QueueDetail.primary(next);
    TextView play =
        host.ui.button(
            nextLabel.isEmpty() ? "Play queue" : "Continue · " + nextLabel,
            R.drawable.lucide_play,
            () -> host.nativeQueuePlayback.startNativeQueue(queue),
            true);
    play.setContentDescription(
        next == null ? "Play queue" : "Continue. " + QueueDetail.spoken(next));
    play.setTag("full-queue-play");
    // A long title ends in an ellipsis; the row shrinks Continue when the controls after it need room.
    play.setSingleLine(true);
    play.setEllipsize(android.text.TextUtils.TruncateAt.END);
    play.setMaxWidth(host.dp(560));
    return play;
  }

  /**
   * Words the switch for the view it leads to. It is as wide as its longer label in both views,
   * so its edges do not move under the pointer when it is pressed.
   */
  private void switchLabel(TextView switcher, boolean isWhole, int items) {
    String toWhole = "Show whole queue · " + QueueDetail.count(items, "item");
    String toUpNext = "Show up next only";
    switcher.setText(isWhole ? toUpNext : toWhole);
    host.ui.withIcon(switcher, isWhole ? R.drawable.lucide_list_start : R.drawable.lucide_list_ordered);
    float text = Math.max(switcher.getPaint().measureText(toWhole), switcher.getPaint().measureText(toUpNext));
    switcher.setMinWidth(
        (int) Math.ceil(text) + switcher.getCompoundPaddingLeft() + switcher.getCompoundPaddingRight());
  }

  /** A redrawn list fades in, so the viewer sees that it changed. */
  private static void fadeIn(View area) {
    area.setAlpha(0f);
    area.animate().alpha(1f).setDuration(180).start();
  }

  private void foldLabel(TextView fold, int watched) {
    fold.setText((host.isWatchedShown ? "Hide " : "Show ") + QueueDetail.count(watched, "watched item"));
    host.ui.withIcon(fold, host.isWatchedShown ? R.drawable.lucide_eye_off : R.drawable.lucide_eye);
    fold.setTag("watched-fold");
  }

  private void chip(LinearLayout row, String label, int icon) {
    TextView chip = host.ui.text(label, 13, TvUi.WHITE);
    chip.setPadding(host.dp(12), host.dp(7), host.dp(12), host.dp(7));
    chip.setBackground(host.ui.shape(TvUi.PANEL, 0, 16));
    host.ui.withIcon(chip, icon);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
    lp.rightMargin = host.dp(10);
    row.addView(chip, lp);
  }

  private void note(LinearLayout parent, String text) {
    host.ui.gap(parent, 12);
    TextView note = host.ui.text(text, 14, TvUi.MUTED);
    host.ui.withIcon(note, R.drawable.lucide_info);
    parent.addView(note);
  }

  View lineupDivider(JSONObject full, long lineupMs) {
    LinearLayout box = host.ui.column();
    box.setPadding(host.dp(20), host.dp(16), host.dp(20), host.dp(16));
    box.setBackground(host.ui.shape(TvTheme.ACCENT_SURFACE, TvTheme.ACCENT_BORDER, 9));
    TextView title = host.ui.title("Tonight's lineup ends here", 17);
    title.setTextColor(TvUi.ACCENT);
    box.addView(title);
    host.ui.gap(box, 8);
    box.addView(host.ui.text(QueueDetail.lineupNote(full, lineupMs), 14, TvUi.MUTED));
    box.setTag("lineup-end");
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
    lp.setMargins(0, host.dp(10), host.dp(14), host.dp(18));
    box.setLayoutParams(lp);
    return box;
  }
}
