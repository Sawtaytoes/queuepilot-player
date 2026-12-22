package dev.queuepilot.player;

import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

/**
 * The wide picture behind a title page: at the top right, faded into the page on its left and
 * bottom, as Home's is. It scrolls away with the page, so no poster grid is drawn over it, and it
 * holds no text or focus.
 */
@androidx.media3.common.util.UnstableApi
final class TitleBackdrop {
  private static final int WIDTH = 640, HEIGHT = 360;

  private TitleBackdrop() {}

  /** Puts an empty backdrop behind the page that {@link MainActivity#shell} just made. */
  static ImageView add(MainActivity host) {
    ImageView view = new ImageView(host);
    view.setScaleType(ImageView.ScaleType.CENTER_CROP);
    view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    view.setAlpha(0f);
    view.setForeground(
        new LayerDrawable(
            new android.graphics.drawable.Drawable[] {
              fade(GradientDrawable.Orientation.LEFT_RIGHT),
              fade(GradientDrawable.Orientation.BOTTOM_TOP)
            }));
    ((ViewGroup) host.contentScroll.getParent())
        .addView(
            view,
            0,
            new FrameLayout.LayoutParams(
                host.dp(WIDTH), host.dp(HEIGHT), Gravity.TOP | Gravity.END));
    View page = host.contentScroll;
    page.getViewTreeObserver()
        .addOnScrollChangedListener(() -> view.setTranslationY(-page.getScrollY()));
    return view;
  }

  /** Fades in the title's wide picture; a listing may not name one, but the full record does. */
  static void show(MainActivity host, ImageView view, PlexCatalog.Entry entry) {
    String art = entry.facts().optString("art");
    if (art.isEmpty() || art.equals(view.getTag())) return;
    view.setTag(art);
    host.loadArt(view, art, 1280);
    view.animate().alpha(1f).setDuration(320).start();
  }

  /** From the page's own color to a fifth of it, so a bright picture stays behind the words. */
  private static GradientDrawable fade(GradientDrawable.Orientation from) {
    return new GradientDrawable(from, TvTheme.PAGE_FADE);
  }
}
