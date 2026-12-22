package dev.queuepilot.bench.views;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import dev.queuepilot.bench.shared.Look;
import dev.queuepilot.bench.shared.PosterLoader;
import dev.queuepilot.bench.shared.Probe;

/** The parts of the app's TvUi that this screen needs. */
final class Ui {
  final Context context;
  private final Typeface regular, medium;

  Ui(Context context) {
    this.context = context;
    Typeface family = context.getResources().getFont(R.font.outfit);
    regular = Typeface.create(family, 400, false);
    medium = Typeface.create(family, 500, false);
  }

  int dp(float size) {
    return Math.round(size * context.getResources().getDisplayMetrics().density);
  }

  LinearLayout column() {
    LinearLayout view = new LinearLayout(context);
    view.setOrientation(LinearLayout.VERTICAL);
    return view;
  }

  LinearLayout row() {
    return new LinearLayout(context);
  }

  TextView text(String value, int size, int color, boolean isMedium) {
    TextView view = new TextView(context);
    view.setText(value);
    view.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
    view.setTextColor(color);
    view.setTypeface(isMedium ? medium : regular);
    view.setIncludeFontPadding(false);
    view.setMaxLines(1);
    view.setEllipsize(TextUtils.TruncateAt.END);
    return view;
  }

  ImageView picture(String path, int width, int height) {
    ImageView view = new ImageView(context);
    view.setBackgroundColor(Look.PLACEHOLDER);
    PosterLoader.load(context, path, dp(width), dp(height), () -> true, view::setImageBitmap);
    return view;
  }

  /** As TvUi.focusable: a new background for every focus change. {@code ringed} shows the ring. */
  void focusable(View view, View ringed, String id, Probe probe, Runnable onFocus) {
    view.setTag(id);
    view.setFocusable(true);
    view.setClickable(true);
    view.setDefaultFocusHighlightEnabled(false);
    view.setOnClickListener(clicked -> {});
    ringed.setBackground(shape(false, id, probe));
    view.setOnFocusChangeListener(
        (changed, isFocused) -> {
          ringed.setBackground(shape(isFocused, id, probe));
          float scale = isFocused ? Look.FOCUS_SCALE : 1f;
          changed.animate().scaleX(scale).scaleY(scale).setDuration(Look.FOCUS_MS).start();
          if (isFocused) onFocus.run();
        });
  }

  private GradientDrawable shape(boolean isFocused, String id, Probe probe) {
    GradientDrawable shape =
        new GradientDrawable() {
          @Override
          public void draw(Canvas canvas) {
            super.draw(canvas);
            if (isFocused) probe.ringDrawn(id);
          }
        };
    shape.setColor(Color.TRANSPARENT);
    if (isFocused) shape.setStroke(dp(Look.RING_WIDTH), Look.RING);
    return shape;
  }
}
