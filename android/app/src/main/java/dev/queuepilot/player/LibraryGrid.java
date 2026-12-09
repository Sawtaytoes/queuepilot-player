package dev.queuepilot.player;

import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * A library's paged poster grid: its window of loaded pages, the pages before and after it, and
 * the jump-by-letter bar.
 */
@androidx.media3.common.util.UnstableApi
final class LibraryGrid {
  private final MainActivity host;

  LibraryGrid(MainActivity host) {
    this.host = host;
  }

  /** Width kept clear along the right edge of a section grid for the jump-by-letter bar. */
  static final int LETTER_BAR = 44;

  /**
   * The library grid on show: one contiguous window [start, end) of a paged listing, starting
   * on a row boundary. Pages load ahead of focus in both directions; a letter jump replaces
   * the grid with a new window that starts at the letter.
   */
  static final class Grid {
    String path = "", sortParam = "", sectionKey = "";
    LibraryBrowse.Sort sort;
    int columns, pageSize, start, end, total = -1;
    boolean isComplete, isLoadingLater, isLoadingEarlier, isCached, isFolders;
    LinearLayout rows;
    final Map<Integer, View> cards = new HashMap<>();
    List<LibraryBrowse.Letter> letters = List.of();
    final Map<String, TextView> letterViews = new HashMap<>();
    String shownLetter = "";
    /** The first item read, to notice a server that ignores paging and sends it again. */
    JSONObject first;
    /** The card the grid offers focus to first, before the viewer moves. */
    View firstFocus;
  }

  Grid grid;

  /** One page of a paged listing, with the listing's total; the last copy when offline. */
  private interface Page {
    void ready(JSONArray entries, int total, boolean cached);
  }

  private void fetchPage(String path, Page callback, Runnable failure) {
    int request = host.generation;
    long session = host.libraryScreen.allSession;
    String origin = host.server(), secret = host.token(), id = host.activeId;
    java.util.function.Predicate<String> included = host.libraryScreen.includedLibraries();
    host.network.execute(
        () -> {
          JSONObject page;
          boolean cached = false;
          try {
            if (AllLibraries.isPath(path)) {
              // Merged from every included library; there is no saved copy of it offline.
              page = host.allLibraries.page(origin, secret, id, path, session, included, () -> request == host.generation);
              JSONObject merged = page;
              host.runOnUiThread(
                  () -> {
                    if (request == host.generation && id.equals(host.activeId))
                      callback.ready(
                          merged.optJSONArray("entries"), merged.optInt("total", -1), false);
                  });
              return;
            }
            byte[] xml = PlexCatalog.get(PlexCatalog.url(origin, path), secret, 16 * 1024 * 1024);
            page =
                new JSONObject()
                    .put("entries", PlexCatalog.list(xml))
                    .put("total", PlexCatalog.totalSize(xml));
            java.nio.file.Files.write(
                host.cacheFile(id, origin, path).toPath(),
                page.toString().getBytes(StandardCharsets.UTF_8));
          } catch (Exception e) {
            try {
              page =
                  new JSONObject(
                      new String(
                          java.nio.file.Files.readAllBytes(host.cacheFile(id, origin, path).toPath()),
                          StandardCharsets.UTF_8));
              cached = true;
            } catch (Exception missing) {
              host.runOnUiThread(
                  () -> {
                    if (request == host.generation) failure.run();
                  });
              return;
            }
          }
          JSONObject result = page;
          boolean fromCache = cached;
          host.runOnUiThread(
              () -> {
                if (request == host.generation && id.equals(host.activeId))
                  callback.ready(
                      result.optJSONArray("entries") == null
                          ? new JSONArray()
                          : result.optJSONArray("entries"),
                      result.optInt("total", -1),
                      fromCache);
              });
        });
  }

  private void gridStatus(Grid g) {
    if (g.isCached) host.status.setText("Saved listing · your server is currently unavailable");
    else if (g.sort != null && g.total >= 0) host.status.setText(LibraryBrowse.countLine(g.total, g.sort));
    else {
      int count = g.total >= 0 ? g.total : g.end;
      host.status.setText(count + (count == 1 ? " title" : " titles"));
    }
  }

  /**
   * Loads the page after the window. {@code focusIndex} is the item to focus when this is the
   * window's first page (a letter jump), or -1 for the remembered or first item.
   */
  void loadLater(Grid g, int focusIndex) {
    if (g.isLoadingLater || g.isComplete) return;
    g.isLoadingLater = true;
    int from = g.end;
    boolean isFirst = g.start == g.end;
    fetchPage(
        LibraryBrowse.pagePath(g.path, g.sortParam, from, g.pageSize),
        (entries, total, cached) -> {
          if (g != grid) return;
          g.isLoadingLater = false;
          if (total >= 0) g.total = total;
          g.isCached |= cached;
          int count = entries.length();
          if (count == 0 && isFirst && from > 0) {
            // The remembered place is past the end now; start again at the first title.
            g.start = g.end = 0;
            loadLater(g, -1);
            return;
          }
          if (!isFirst && LibraryBrowse.isRepeat(g.first, entries)) {
            // The server ignored paging and sent the listing again: it is complete.
            g.isComplete = true;
            gridStatus(g);
            return;
          }
          if (isFirst) g.first = entries.optJSONObject(0);
          appendRows(g, entries, from, false);
          g.end = from + count;
          // More than a page means the server ignored paging and sent the whole listing.
          g.isComplete =
              count < g.pageSize || count > g.pageSize || (g.total >= 0 && g.end >= g.total);
          gridStatus(g);
          if (!isFirst) return;
          if (count == 0) {
            if (!cached) host.status.setText("No titles found in this library.");
            return;
          }
          View target = focusIndex >= 0 ? g.cards.get(focusIndex) : null;
          // A jump is chosen on the bar, so its title takes focus even after a touch.
          if (target != null) target.requestFocusFromTouch();
          else {
            g.firstFocus = g.cards.get(from);
            host.focusFirst(g.firstFocus);
          }
        },
        () -> {
          if (g != grid) return;
          g.isLoadingLater = false;
          if (!isFirst) return;
          host.status.setText("Your server is unavailable and this listing isn't saved yet.");
          host.content.addView(host.ui.button("Try again", () -> host.render(host.current), true));
        });
  }

  /** Loads the page before the window and keeps the focused poster where it was on screen. */
  private void loadEarlier(Grid g) {
    if (g.isLoadingEarlier || g.start <= 0) return;
    g.isLoadingEarlier = true;
    int from = LibraryBrowse.earlierStart(g.start, g.pageSize), size = g.start - from;
    fetchPage(
        LibraryBrowse.pagePath(g.path, g.sortParam, from, size),
        (entries, total, cached) -> {
          if (g != grid) return;
          g.isLoadingEarlier = false;
          if (entries.length() != size) return; // the listing changed; keep the window as is
          View anchor = g.rows.getChildCount() > 0 ? g.rows.getChildAt(0) : null;
          int before = anchor == null ? 0 : anchor.getTop();
          appendRows(g, entries, from, true);
          g.start = from;
          if (anchor != null)
            anchor
                .getViewTreeObserver()
                .addOnPreDrawListener(
                    new android.view.ViewTreeObserver.OnPreDrawListener() {
                      @Override
                      public boolean onPreDraw() {
                        anchor.getViewTreeObserver().removeOnPreDrawListener(this);
                        host.contentScroll.scrollBy(0, anchor.getTop() - before);
                        return true;
                      }
                    });
        },
        () -> {
          if (g == grid) g.isLoadingEarlier = false;
        });
  }

  /** Adds whole rows of posters, after the window or, for {@code isBefore}, above it. */
  private void appendRows(Grid g, JSONArray entries, int from, boolean isBefore) {
    int at = 0;
    LinearLayout row = null;
    for (int i = 0; i < entries.length(); i++) {
      if (i % g.columns == 0) {
        row = host.ui.row();
        if (from + i == 0) row.setTag("poster-row-first");
        View gap = new View(host);
        if (isBefore) {
          g.rows.addView(row, at++);
          g.rows.addView(gap, at++, new LinearLayout.LayoutParams(1, host.dp(22)));
        } else {
          g.rows.addView(row);
          g.rows.addView(gap, new LinearLayout.LayoutParams(1, host.dp(22)));
        }
      }
      int index = from + i;
      View card = host.libraryScreen.poster(PlexCatalog.Entry.fromJson(entries.optJSONObject(i)), index);
      View.OnFocusChangeListener outline = card.getOnFocusChangeListener();
      card.setOnFocusChangeListener(
          (v, focused) -> {
            outline.onFocusChange(v, focused);
            if (focused) gridFocused(g, index);
          });
      g.cards.put(index, card);
      row.addView(card);
    }
  }

  private void gridFocused(Grid g, int index) {
    if (g != grid) return;
    if (LibraryBrowse.needsLater(index, g.end, g.columns, g.isComplete)) loadLater(g, -1);
    if (LibraryBrowse.needsEarlier(index, g.start, g.columns)) loadEarlier(g);
    LibraryBrowse.Letter letter = LibraryBrowse.letterAt(g.letters, index);
    showLetter(g, letter == null ? "" : letter.key());
  }

  /** The jump-by-letter bar, from the section's first-character index, under title order. */
  void loadLetters(Grid g) {
    int request = host.generation;
    String origin = host.server(), secret = host.token(), path = "/library/sections/" + g.sectionKey;
    String id = host.activeId;
    java.util.function.Predicate<String> included = host.libraryScreen.includedLibraries();
    boolean isAll = AllLibraries.isPath(g.path);
    long session = host.libraryScreen.allSession;
    host.network.execute(
        () -> {
          try {
            List<LibraryBrowse.Letter> letters =
                isAll
                    ? host.allLibraries.letters(origin, secret, id, session, included, () -> request == host.generation)
                    : PlexCatalog.letters(
                        PlexCatalog.get(
                            PlexCatalog.url(origin, path + "/firstCharacter"),
                            secret,
                            1024 * 1024));
            host.runOnUiThread(
                () -> {
                  if (request == host.generation && g == grid && !letters.isEmpty())
                    drawLetterBar(g, letters);
                });
          } catch (Exception ignored) {
            // The grid still scrolls without the bar.
          }
        });
  }

  private void drawLetterBar(Grid g, List<LibraryBrowse.Letter> letters) {
    g.letters = letters;
    LinearLayout bar = host.ui.column();
    bar.setGravity(Gravity.CENTER_HORIZONTAL);
    bar.setTag("letter-bar");
    int height = host.getResources().getDisplayMetrics().heightPixels;
    // Every letter fits on the screen at any Display size: the cells shrink to fit.
    int cell = Math.max(host.dp(12), Math.min(host.dp(30), (height - host.dp(32)) / letters.size()));
    for (LibraryBrowse.Letter letter : letters) {
      TextView view = new TextView(host);
      view.setText(letter.title());
      view.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, cell * .56f);
      view.setTypeface(host.ui.medium());
      view.setTextColor(TvUi.MUTED);
      view.setGravity(Gravity.CENTER);
      view.setIncludeFontPadding(false);
      // The bar outlives a jump, so it always acts on the grid on show.
      host.ui.focusable(view, () -> jumpTo(letter), Color.TRANSPARENT, 6);
      view.setContentDescription("Jump to " + letter.title());
      g.letterViews.put(letter.key(), view);
      bar.addView(view, new LinearLayout.LayoutParams(host.dp(LETTER_BAR - 8), cell));
    }
    FrameLayout.LayoutParams lp =
        new FrameLayout.LayoutParams(host.dp(LETTER_BAR - 4), -2, Gravity.END | Gravity.CENTER_VERTICAL);
    lp.rightMargin = host.dp(4);
    host.shellRoot.addView(bar, lp);
    View focused = host.getWindow().getDecorView().findFocus();
    for (Map.Entry<Integer, View> card : g.cards.entrySet())
      if (card.getValue() == focused) gridFocused(g, card.getKey());
  }

  /** Marks the letter of the focused title in the bar. */
  private void showLetter(Grid g, String key) {
    if (key.equals(g.shownLetter)) return;
    TextView old = g.letterViews.get(g.shownLetter), now = g.letterViews.get(key);
    if (old != null) old.setTextColor(TvUi.MUTED);
    if (now != null) now.setTextColor(TvUi.ACCENT);
    g.shownLetter = key;
  }

  /** Starts the grid at the first title of {@code letter} and focuses it. */
  private void jumpTo(LibraryBrowse.Letter letter) {
    Grid g = grid;
    if (g == null) return;
    int offset = LibraryBrowse.offsetOf(g.letters, letter.key());
    if (offset < 0) return;
    View cached = g.cards.get(offset);
    if (cached != null) {
      cached.requestFocusFromTouch();
      return;
    }
    Grid jumped = new Grid();
    jumped.path = g.path;
    jumped.sectionKey = g.sectionKey;
    jumped.sort = g.sort;
    jumped.sortParam = g.sortParam;
    jumped.columns = g.columns;
    jumped.pageSize = g.pageSize;
    jumped.total = g.total;
    jumped.letters = g.letters;
    jumped.letterViews.putAll(g.letterViews);
    jumped.start = jumped.end = LibraryBrowse.rowStart(offset, g.columns);
    jumped.rows = host.ui.column();
    int at = host.content.indexOfChild(g.rows);
    host.content.removeView(g.rows);
    host.content.addView(jumped.rows, at);
    showLetter(g, "");
    grid = jumped;
    host.status.setText("Jumping to " + letter.title() + "…");
    loadLater(jumped, offset);
  }
}
