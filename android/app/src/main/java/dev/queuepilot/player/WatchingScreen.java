package dev.queuepilot.player;

import android.view.View;
import android.widget.LinearLayout;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Watching: every queue as a card, filtered by the people Who's watching chose. Home's guide
 * shows each queue's lineup; this screen keeps the cards and each queue's Up next.
 */
@androidx.media3.common.util.UnstableApi
final class WatchingScreen {
  private final MainActivity host;

  WatchingScreen(MainActivity host) {
    this.host = host;
  }

  void queues() {
    host.shell("Watching");
    host.heading("QueuePilot", "Your watching queues");
    String origin = host.prefs().getString("queue-origin", "");
    if (origin.isEmpty()) {
      host.status.setText("Connect your QueuePilot server to see your queues here.");
      host.content.addView(host.ui.button("Connect QueuePilot", host.settingsScreen::queueSetup, true));
      return;
    }
    Set<String> selected = new HashSet<>(host.prefs().getStringSet("queue-people", Set.of()));
    host.ui.action(
        host.content, "Who's watching", R.drawable.lucide_users, () -> host.navigate(new Screen("who")), false);
    host.status.setText(selected.isEmpty() ? "All queues · loading…" : "Finding your queues…");
    LinearLayout area = host.ui.column();
    host.ui.gap(host.content, 16);
    host.content.addView(area);
    int request = host.generation;
    host.queueLoader.loadLiveQueueLists(
        origin,
        (all, shown) -> {
          if (request != host.generation) return;
          JSONArray queues = shown.optJSONArray("queues");
          host.status.setText(
              (selected.isEmpty() ? "All people" : selectedPeopleLabel(selected))
                  + " · "
                  + (queues == null ? 0 : queues.length())
                  + " queues");
          // A live answer after saved queues replaces them, keeping focus in the grid.
          View focused = host.getWindow().getDecorView().findFocus();
          boolean isFocusInside = focused != null && HomeScreen.isWithin(focused, area);
          area.removeAllViews();
          View first = host.queueCards.renderQueueGroups(area, all, shown, origin);
          if (isFocusInside && first != null) first.requestFocus();
        },
        error -> {
          if (request == host.generation)
            host.status.setText("QueuePilot couldn't load the TV queues. " + error.getMessage());
        });
  }

  private String selectedPeopleLabel(Set<String> ids) {
    List<String> names = new ArrayList<>();
    for (int i = 0; i < host.queuePeople.length(); i++) {
      JSONObject p = host.queuePeople.optJSONObject(i);
      if (p != null && ids.contains(p.optString("id"))) names.add(p.optString("displayName"));
    }
    return String.join(" + ", names);
  }
}
