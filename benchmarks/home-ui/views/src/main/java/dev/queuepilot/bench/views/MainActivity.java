package dev.queuepilot.bench.views;

import android.app.Activity;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import dev.queuepilot.bench.shared.Catalog;
import dev.queuepilot.bench.shared.Look;
import dev.queuepilot.bench.shared.Probe;

/**
 * The screen as the app's Java screens build one: every row and card is created at once in
 * LinearLayouts inside ScrollViews, and a focus change gives the card a new background.
 */
public final class MainActivity extends Activity {
  private Probe probe;
  private Ui ui;
  private Catalog catalog;
  private Hero hero;

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    probe = new Probe(this);
    ui = new Ui(this);
    catalog = new Catalog(this);
    hero = new Hero(ui);
    FrameLayout root = new FrameLayout(this);
    root.setBackgroundColor(Look.BACKGROUND);
    root.addView(hero.view, new FrameLayout.LayoutParams(-1, -1));

    PinnedColumn scroll = new PinnedColumn(this, ui.dp(Look.ROW_LABEL + Look.ROW_TOP));
    LinearLayout rows = ui.column();
    View first = null;
    for (int row = 0; row < Look.ROWS; row++) {
      LinearLayout cards = ui.row();
      cards.setPadding(ui.dp(Look.ROW_START), ui.dp(Look.ROW_TOP), ui.dp(Look.ROW_END), 0);
      cards.setClipToPadding(false);
      cards.setClipChildren(false);
      for (int column = 0; column < Look.COLUMNS; column++) {
        View card = card(row, column);
        if (first == null) first = card;
        cards.addView(card);
      }
      PinnedRow line = new PinnedRow(this, ui.dp(Look.ROW_START));
      line.addView(cards);
      LinearLayout section = ui.column();
      TextView label = ui.text(catalog.rows[row], 18, Look.TEXT, true);
      label.setPadding(ui.dp(Look.ROW_START), 0, 0, 0);
      section.addView(label, new LinearLayout.LayoutParams(-1, ui.dp(Look.ROW_LABEL)));
      section.addView(line, new LinearLayout.LayoutParams(-1, ui.dp(Look.ROW_HEIGHT - Look.ROW_LABEL)));
      rows.addView(section, new LinearLayout.LayoutParams(-1, ui.dp(Look.ROW_HEIGHT)));
    }
    rows.setPadding(0, 0, 0, ui.dp(Look.ROWS_END));
    scroll.addView(rows);
    FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(-1, -1);
    at.leftMargin = ui.dp(Look.RAIL_WIDTH);
    at.topMargin = ui.dp(Look.HERO_HEIGHT);
    root.addView(scroll, at);
    root.addView(rail(), new FrameLayout.LayoutParams(ui.dp(Look.RAIL_WIDTH), -1));
    setContentView(root);
    root.getViewTreeObserver()
        .addOnGlobalFocusChangeListener(
            (from, to) -> {
              if (to != null && to.getTag() instanceof String id) probe.focused(id);
            });
    first.requestFocus();
  }

  private View card(int row, int column) {
    int title = Look.title(row, column);
    LinearLayout card = ui.column();
    int ring = ui.dp(Look.RING_WIDTH);
    LinearLayout frame = ui.column();
    frame.setPadding(ring, ring, ring, ring);
    frame.addView(
        ui.picture(Look.poster(title), Look.POSTER_WIDTH, Look.POSTER_HEIGHT),
        new LinearLayout.LayoutParams(ui.dp(Look.POSTER_WIDTH), ui.dp(Look.POSTER_HEIGHT)));
    card.addView(frame, new LinearLayout.LayoutParams(-1, ui.dp(Look.FRAME_HEIGHT)));
    LinearLayout.LayoutParams under = new LinearLayout.LayoutParams(-1, ui.dp(Look.TITLE_LINE));
    under.topMargin = ui.dp(Look.TITLE_GAP);
    card.addView(ui.text(catalog.titles[title], 14, Look.TEXT, true), under);
    card.addView(
        ui.text(catalog.subtitles[title], 12, Look.MUTED, false),
        new LinearLayout.LayoutParams(-1, ui.dp(Look.SUBTITLE_LINE)));
    ui.focusable(card, frame, Look.cardId(row, column), probe, () -> show(title));
    card.setId(View.generateViewId());
    // Focus stays in the rows at their top and right ends.
    if (row == 0) card.setNextFocusUpId(card.getId());
    if (column == Look.COLUMNS - 1) card.setNextFocusRightId(card.getId());
    LinearLayout.LayoutParams size =
        new LinearLayout.LayoutParams(ui.dp(Look.CARD_WIDTH), ui.dp(Look.CARD_HEIGHT));
    size.rightMargin = column == Look.COLUMNS - 1 ? 0 : ui.dp(Look.CARD_GAP);
    card.setLayoutParams(size);
    return card;
  }

  private void show(int title) {
    hero.show(catalog.titles[title], catalog.metas[title], Look.backdrop(title));
  }

  private View rail() {
    LinearLayout rail = ui.column();
    rail.setPadding(ui.dp(8), ui.dp(100), ui.dp(8), 0);
    for (int i = 0; i < catalog.rail.length; i++) {
      TextView item = ui.text(catalog.rail[i], 14, Look.MUTED, true);
      item.setGravity(android.view.Gravity.CENTER);
      ui.focusable(item, item, "rail-" + i, probe, () -> {});
      rail.addView(item, new LinearLayout.LayoutParams(-1, ui.dp(Look.RAIL_ITEM)));
    }
    return rail;
  }

  @Override
  public boolean dispatchKeyEvent(KeyEvent event) {
    probe.key(event);
    return super.dispatchKeyEvent(event);
  }
}
