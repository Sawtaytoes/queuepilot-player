package dev.queuepilot.bench.views;

import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import dev.queuepilot.bench.shared.Look;
import dev.queuepilot.bench.shared.PosterLoader;

/** The focused title's name, facts, and backdrop. The old backdrop stays until the new one is ready. */
final class Hero {
  final FrameLayout view;
  private final Ui ui;
  private final ImageView backdrop;
  private final TextView title, meta;
  private String wanted = "";

  Hero(Ui ui) {
    this.ui = ui;
    view = new FrameLayout(ui.context);
    backdrop = new ImageView(ui.context);
    int width = ui.dp(Look.BACKDROP_WIDTH), height = ui.dp(Look.BACKDROP_HEIGHT);
    view.addView(backdrop, new FrameLayout.LayoutParams(width, height, Gravity.END | Gravity.TOP));
    scrim(GradientDrawable.Orientation.LEFT_RIGHT, width, height);
    scrim(GradientDrawable.Orientation.BOTTOM_TOP, width, height);
    title = ui.text("", 34, Look.TEXT, true);
    meta = ui.text("", 15, Look.MUTED, false);
    add(title, 64, 44);
    add(meta, 116, 22);
  }

  private void scrim(GradientDrawable.Orientation orientation, int width, int height) {
    View scrim = new View(ui.context);
    scrim.setBackground(
        new GradientDrawable(orientation, new int[] {Look.BACKGROUND, Look.BACKGROUND & 0xFFFFFF}));
    view.addView(scrim, new FrameLayout.LayoutParams(width, height, Gravity.END | Gravity.TOP));
  }

  private void add(View child, int top, int height) {
    FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(ui.dp(560), ui.dp(height));
    at.leftMargin = ui.dp(Look.RAIL_WIDTH + Look.ROW_START);
    at.topMargin = ui.dp(top);
    view.addView(child, at);
  }

  void show(String name, String facts, String path) {
    title.setText(name);
    meta.setText(facts);
    wanted = path;
    PosterLoader.load(
        ui.context,
        path,
        ui.dp(Look.BACKDROP_WIDTH),
        ui.dp(Look.BACKDROP_HEIGHT),
        () -> path.equals(wanted),
        backdrop::setImageBitmap);
  }
}
