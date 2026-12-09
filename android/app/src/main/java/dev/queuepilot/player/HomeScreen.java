package dev.queuepilot.player;

import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;

/**
 * Home without QueuePilot: the demo, or a Plex library with a card to connect QueuePilot, then
 * the continue row and the libraries. With QueuePilot connected, Home is the guide ({@link
 * GuideHome}).
 */
@androidx.media3.common.util.UnstableApi
final class HomeScreen {
  private final MainActivity host;

  HomeScreen(MainActivity host) {
    this.host = host;
  }

  void drawHome() {
    if (host.guideHome.isShown()) {
      host.guideHome.open();
      return;
    }
    host.shell("Home");
    host.heading(
        host.profile == null ? "DEMO · " + host.profileName() : "Welcome, " + host.profileName(),
        "What are we watching?");
    host.status.setText("Your people. Your queues. Your library.");
    LinearLayout cards = host.horizontal();
    int width = (host.mainWidth - 48) / 3;
    if (host.profile == null) {
      StoryOrder.Item next = host.demo.next(host.completed());
      cards.addView(
          host.ui.card(
              host.profileName() + " · Watching",
              "Ready when you are",
              next == null
                  ? "You have finished this demo sequence."
                  : "Next: Orbit Nine · " + next.label(),
              "View demo queue",
              () -> host.navigate(new Screen("demo")),
              width));
      cards.addView(
          host.ui.card(
              "Watching together",
              "Watch together",
              "Shared queues will use the QueuePilot engine's audience rules.",
              "Explore shared queues",
              () -> host.navigate(new Screen("queues")),
              width));
      cards.addView(
          host.ui.card(
              "Your library",
              "Make yourself at home",
              "Connect Plex with a code from your phone. Your library is discovered automatically.",
              "Sign in with Plex",
              () -> host.navigate(new Screen("signin")),
              width));
    } else {
      cards.addView(
          host.ui.card(
              "Your library",
              "Browse something new",
              host.profile.optString("serverName", "Your media server"),
              "Browse library",
              () -> host.navigate(new Screen("library", "/library/sections", "Your library", null)),
              width));
      cards.addView(
          host.ui.card(
              "QueuePilot",
              "Connect your queues",
              "Your QueuePilot watching queues will appear here.",
              "Connect QueuePilot",
              () -> host.navigate(new Screen("queues")),
              width),
          0);
    }
    host.ui.primaryCard(cards.getChildAt(0));
    host.focusFirst(cards.getChildAt(0));
    host.section("Continue your story");
    if (host.profile == null) {
      host.demoCatalog.demoHero();
      host.section("Browse your library");
      host.demoCatalog.demoPosters();
    } else {
      LinearLayout continuation = host.ui.column();
      host.content.addView(continuation);
      TextView loading = host.ui.text("Finding your next episode…", 16, TvUi.MUTED);
      continuation.addView(loading);
      host.fetch(
          "/library/onDeck",
          (entries, cached) -> {
            continuation.removeAllViews();
            if (entries.length() == 0)
              continuation.addView(
                  host.ui.text("Choose a title below to start watching.", 16, TvUi.MUTED));
            else
              continuation.addView(mediaHero(PlexCatalog.Entry.fromJson(entries.optJSONObject(0))));
          },
          () ->
              loading.setText(
                  "Continue watching is unavailable. You can still browse your libraries below."));
      host.section("Browse your library");
      LinearLayout libraries = host.horizontal();
      host.fetch(
          "/library/sections",
          (entries, cached) -> {
            for (int i = 0; i < entries.length(); i++) {
              PlexCatalog.Entry entry = PlexCatalog.Entry.fromJson(entries.optJSONObject(i));
              libraries.addView(
                  host.ui.card(
                      "Library",
                      entry.title(),
                      "Browse titles on " + host.profile.optString("serverName", "your server") + ".",
                      "Open library",
                      () -> host.navigate(new Screen("library", entry.children(), entry.title(), null)),
                      Math.min(250, (host.mainWidth - 48) / 3)));
            }
          },
          () ->
              libraries.addView(
                  host.ui.text("Server unavailable. Try again from Series or Movies.", 15, TvUi.MUTED)));
    }
  }

  static boolean isWithin(View view, ViewGroup parent) {
    for (View v = view; v != null; v = v.getParent() instanceof View ? (View) v.getParent() : null)
      if (v == parent) return true;
    return false;
  }

  private View mediaHero(PlexCatalog.Entry entry) {
    LinearLayout hero = host.ui.row();
    hero.setPadding(host.dp(24), host.dp(20), host.dp(24), host.dp(20));
    hero.setBackground(host.ui.shape(TvTheme.SURFACE_RAISED, 0, 12));
    LinearLayout labels = host.ui.column();
    // The media server's own on-deck item: name that source, never imply it is a queue's next
    // item, and name the server rather than the provider.
    String source = host.profile == null ? "" : host.profile.optString("serverName");
    String eyebrow = source.isEmpty() ? "" : source.toUpperCase(Locale.ROOT) + " · ";
    labels.addView(host.ui.text(eyebrow + "CONTINUE WATCHING", 12, TvUi.ACCENT));
    host.ui.gap(labels, 12);
    labels.addView(host.ui.title(entry.primary(), 29));
    host.ui.gap(labels, 14);
    String line = MainActivity.episodeLine(entry, "");
    if (!line.isEmpty()) labels.addView(host.ui.text(line, 16, TvUi.MUTED));
    host.ui.gap(labels, 14);
    TextView view =
        host.ui.button(
            "View title",
            R.drawable.lucide_film,
            () -> host.navigate(new Screen("details", "", "", entry)),
            true);
    view.setContentDescription("View title. " + entry.spoken());
    labels.addView(view);
    hero.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
    ImageView image = new ImageView(host);
    image.setScaleType(ImageView.ScaleType.CENTER_CROP);
    boolean isShowPoster = !entry.posterThumb().equals(entry.thumb());
    hero.addView(image, new LinearLayout.LayoutParams(host.dp(isShowPoster ? 124 : 240), host.dp(185)));
    host.loadArt(image, entry.posterThumb(), 720);
    return hero;
  }
}
