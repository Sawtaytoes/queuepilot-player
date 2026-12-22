package dev.queuepilot.player;

import android.content.SharedPreferences;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The library screens behind Series and Movies: the library list, a library's Sort and Search
 * tools, and the poster cards of every grid.
 */
@androidx.media3.common.util.UnstableApi
final class LibraryScreen {
  private final MainActivity host;

  LibraryScreen(MainActivity host) {
    this.host = host;
  }

  /** The open All Movies and Shows screen's read session ({@link AllLibrariesSource#open}). */
  long allSession;

  private LibraryOptionsPanel.Keys libraryKeys(String section) {
    String server = host.profile.optString("serverId");
    return new LibraryOptionsPanel.Keys(
        sortPreference(section),
        LibraryOptions.viewKey(host.activeId, server, section),
        LibraryOptions.includeKey(host.activeId, server, section));
  }

  /** Whether All Movies and Shows includes a library, for the profile on show. Any thread. */
  java.util.function.Predicate<String> includedLibraries() {
    SharedPreferences stored = host.prefs();
    String id = host.activeId, server = host.profile == null ? "" : host.profile.optString("serverId");
    return section ->
        LibraryOptions.isIncluded(
            stored.getString(LibraryOptions.includeKey(id, server, section), ""),
            stored.getString(LibraryOptions.viewKey(id, server, section), ""));
  }

  void browseType(String type, String title) {
    if (host.profile == null) {
      host.navigate(new Screen("demo"));
      return;
    }
    host.navigate(new Screen("library", "/library/sections", title, null));
  }

  private String sortPreference(String section) {
    return "library-sort:" + host.activeId + ":" + host.profile.optString("serverId") + ":" + section;
  }

  void load(String path, String title) {
    if (host.profile == null) {
      host.render(new Screen("welcome"));
      return;
    }
    String rail = title.equals("Series") ? "Series" : title.equals("Movies") ? "Movies" : "";
    // The few libraries of the library list stay in a plain column; every other listing is paged.
    boolean isList = path.equals("/library/sections");
    LazyPage page = isList ? null : LazyPage.open(host, rail);
    if (isList) host.shell(rail);
    boolean isAll = AllLibraries.isPath(path);
    if (isAll) allSession = host.allLibraries.open();
    String section = isAll ? AllLibraries.SEARCH_SECTION : LibraryBrowse.sectionKey(path);
    // A library viewed as Folders lists its folders from the top, with no sort or letter bar.
    boolean isFolders =
        !isAll
            && !section.isEmpty()
            && LibraryOptions.isFolders(host.prefs().getString(libraryKeys(section).view(), ""));
    if (!section.isEmpty() && !isFolders) {
      // The letter bar sits along the right edge, so the grid leaves it room.
      host.mainWidth -= LibraryGrid.LETTER_BAR;
      host.content.setPadding(
          host.content.getPaddingLeft(),
          host.content.getPaddingTop(),
          host.dp(32 + LibraryGrid.LETTER_BAR),
          host.content.getPaddingBottom());
    }
    host.heading("", title);
    host.status.setText("Loading your library…");
    if (isList) {
      loadSections(path, title);
      return;
    }
    java.util.regex.Matcher parent =
        java.util.regex.Pattern.compile("/library/metadata/(\\d+)/children").matcher(path);
    if (parent.matches()) {
      // A show or season lists its children under its own summary, facts and cast.
      LinearLayout header = host.ui.column();
      host.content.addView(header);
      host.titleScreen.loadParentHeader(parent.group(1), header);
    }
    LibraryBrowse.Sort sort =
        section.isEmpty() || isFolders
            ? null
            : LibraryBrowse.sort(host.prefs().getString(sortPreference(section), ""));
    int columns = host.columns(5);
    LibraryGrid.Grid g =
        new LibraryGrid.Grid(
            page,
            isFolders ? LibraryOptions.folderRoot(section) : path,
            section,
            sort,
            isFolders,
            columns,
            LibraryBrowse.restoreStart(host.current.position(), columns));
    if (!section.isEmpty()) libraryTools(g, title);
    if (!section.isEmpty() && !isAll) {
      // Recently Added, on the library's first screen only, above the grid.
      LinearLayout recent = host.ui.column();
      host.content.addView(recent);
      boolean isFresh = host.focusMemory.getOrDefault(host.current, "").isEmpty();
      new RecentlyAddedRow(host.screenHost)
          .load(
              section,
              host.sectionTypes.getOrDefault(section, ""),
              recent,
              isFresh,
              g::restingFocus);
    }
    host.libraryGrid.open(g);
  }

  /** Sort and Search for a library section, above its grid. */
  private void libraryTools(LibraryGrid.Grid g, String title) {
    LinearLayout tools = host.ui.row();
    TextView sort =
        host.ui.button(
            LibraryOptionsPanel.buttonLabel(g.isFolders(), g.getSort()),
            g.isFolders() ? R.drawable.lucide_folder : R.drawable.lucide_arrow_up_down,
            () -> sortPanel(g, title),
            false);
    sort.setContentDescription(g.isFolders() ? "Options, Folders" : "Sort, " + g.getSort().label());
    tools.addView(sort);
    TextView find =
        host.ui.button(
            "Search",
            R.drawable.lucide_search,
            () -> host.navigate(new Screen("search", g.getSectionKey(), title, null)),
            false);
    find.setContentDescription("Search " + title);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
    lp.leftMargin = host.dp(12);
    tools.addView(find, lp);
    host.content.addView(tools);
    host.ui.gap(host.content, 22);
  }

  /** The library's sorts and options in a side panel, kept for this library and profile. */
  private void sortPanel(LibraryGrid.Grid g, String title) {
    String path = host.current.path();
    LibraryOptionsPanel.show(
        host.screenHost,
        host.prefs(),
        libraryKeys(g.getSectionKey()),
        title,
        AllLibraries.isPath(path),
        g.getSort(),
        // The same screen, in its new order or view, starting at its first title.
        () -> host.render(new Screen("library", path, title, null, 0)));
  }

  /** The library list behind Series or Movies: a few libraries, never paged. */
  private void loadSections(String path, String title) {
    host.fetch(
        path,
        (entries, cached) -> {
          for (int i = 0; i < entries.length(); i++)
            host.sectionTypes.put(
                entries.optJSONObject(i).optString("key"),
                entries.optJSONObject(i).optString("libraryType"));
          if (Set.of("Series", "Movies").contains(title)) {
            JSONArray matching = new JSONArray();
            String type = title.equals("Series") ? "show" : "movie";
            for (int i = 0; i < entries.length(); i++)
              if (entries.optJSONObject(i).optString("libraryType").equals(type))
                matching.put(entries.optJSONObject(i));
            entries = matching;
          }
          host.status.setText(
              cached
                  ? "Saved listing · your server is currently unavailable"
                  : entries.length() + (entries.length() == 1 ? " library" : " libraries"));
          if (entries.length() == 0) {
            host.status.setText("No libraries found on this server.");
            return;
          }
          entries = withAllLibraries(entries);
          LinearLayout row = null;
          View first = null;
          int columns = host.columns(5);
          for (int i = 0; i < entries.length(); i++) {
            if (i % columns == 0) {
              row = host.ui.row();
              row.setTag(i == 0 ? "poster-row-first" : null);
              host.content.addView(row);
              host.ui.gap(host.content, 22);
            }
            View card = poster(PlexCatalog.Entry.fromJson(entries.optJSONObject(i)));
            row.addView(card);
            if (first == null) first = card;
          }
          if (first != null) host.focusFirst(first);
        },
        () -> {
          host.status.setText("Your server is unavailable and this listing isn't saved yet.");
          host.content.addView(host.ui.button("Try again", () -> host.render(host.current), true));
        });
  }

  /** The library list with All Movies and Shows first. */
  private static JSONArray withAllLibraries(JSONArray entries) {
    JSONArray withAll = new JSONArray();
    try {
      withAll.put(
          new JSONObject()
              .put("key", AllLibraries.SEARCH_SECTION)
              .put("title", AllLibraries.TITLE)
              .put("type", "library")
              .put("children", AllLibraries.PATH));
    } catch (Exception impossible) {
      return entries;
    }
    for (int i = 0; i < entries.length(); i++) withAll.put(entries.opt(i));
    return withAll;
  }

  /**
   * Opens a title, a show, or a folder. {@code index} is its place in a paged grid, or -1; the
   * screen remembers it, so Back restores the grid around it.
   */
  void open(PlexCatalog.Entry entry, int index) {
    if (index >= 0 && host.current != null)
      host.current =
          new Screen(host.current.kind(), host.current.path(), host.current.title(), null, index);
    if (Set.of("movie", "episode").contains(entry.type()))
      host.navigate(new Screen("details", "", "", entry));
    else host.navigate(new Screen("library", entry.children(), entry.title(), null));
  }

  /** A poster card for a row or a list of a few; a paged grid draws {@code LibraryCard}. */
  View poster(PlexCatalog.Entry entry) {
    LinearLayout card = host.ui.column();
    host.ui.padCard(card, 10);
    int width = host.itemWidth(host.columns(5));
    if (entry.type().equals("library") || entry.type().equals("folder")) {
      FrameLayout tile = new FrameLayout(host);
      tile.setBackgroundColor(TvUi.PANEL);
      ImageView icon =
          host.ui.icon(
              entry.type().equals("folder")
                  ? R.drawable.lucide_folder
                  : AllLibraries.isPath(entry.children())
                      ? R.drawable.lucide_layers
                      : R.drawable.lucide_library_big,
              TvUi.ACCENT,
              48);
      tile.addView(icon, new FrameLayout.LayoutParams(host.dp(48), host.dp(48), Gravity.CENTER));
      card.addView(tile, new LinearLayout.LayoutParams(-1, host.dp(150)));
    } else {
      ImageView image = new ImageView(host);
      image.setScaleType(ImageView.ScaleType.CENTER_CROP);
      image.setBackgroundColor(TvUi.PANEL);
      card.addView(image, new LinearLayout.LayoutParams(-1, host.dp(width * 3 / 2)));
      host.loadArt(image, entry.posterThumb(), 720);
    }
    host.ui.gap(card, 10);
    LinearLayout words = host.ui.cardText();
    TextView label = host.ui.title(entry.primary(), 16);
    label.setMaxLines(2);
    label.setEllipsize(TextUtils.TruncateAt.END);
    words.addView(label);
    String line = MainActivity.episodeLine(entry, DetailFacts.kindLine(entry));
    if (!line.isEmpty()) {
      host.ui.gap(words, 5);
      TextView detail = host.ui.text(line, 12, TvUi.MUTED);
      detail.setMaxLines(2);
      detail.setEllipsize(TextUtils.TruncateAt.END);
      words.addView(detail);
    }
    TextView chip = LibraryChip.view(host, host.ui, entry.facts());
    if (chip != null) {
      host.ui.gap(words, 6);
      words.addView(chip, new LinearLayout.LayoutParams(-2, -2));
    }
    card.addView(words);
    host.ui.focusable(
        card,
        () -> open(entry, -1),
        TvUi.BG,
        0);
    card.setContentDescription(LibraryChip.spoken(entry.spoken(), entry.facts()));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(host.dp(width), -2);
    lp.rightMargin = host.dp(14);
    card.setLayoutParams(lp);
    return card;
  }
}
