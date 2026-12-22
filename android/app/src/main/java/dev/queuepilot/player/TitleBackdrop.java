package dev.queuepilot.player;

import android.graphics.drawable.Drawable;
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
  private static final int WIDTH = 640, HEIGHT = 360, FADE_MS = 320;
  private static final String TAG = "title-backdrop";

  private TitleBackdrop() {}

  /**
   * Shows the title's wide picture behind the page that {@link MainActivity#shell} made, once per
   * page. A listing may not name a picture; the full record, which comes later, does. It fades in
   * when the picture is here, not while it loads.
   */
  static void show(MainActivity host, PlexCatalog.Entry entry) {
    String art = entry.facts().optString("art");
    View page = host.contentScroll;
    if (art.isEmpty() || !(page.getParent() instanceof ViewGroup root)) return;
    if (root.findViewWithTag(TAG) != null) return;
    ImageView view = new ImageView(host);
    view.setTag(TAG);
    view.setScaleType(ImageView.ScaleType.CENTER_CROP);
    view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    view.setAlpha(0f);
    view.setForeground(
        new LayerDrawable(
            new Drawable[] {
              new GradientDrawable(
                  GradientDrawable.Orientation.LEFT_RIGHT, TvTheme.PAGE_FADE_BEHIND_TEXT),
              new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, TvTheme.PAGE_FADE)
            }));
    root.addView(
        view,
        0,
        new FrameLayout.LayoutParams(host.dp(WIDTH), host.dp(HEIGHT), Gravity.TOP | Gravity.END));
    // The page's own listener, not the window's: it goes away with the page.
    view.setTranslationY(-page.getScrollY());
    page.setOnScrollChangeListener((v, x, y, oldX, oldY) -> view.setTranslationY(-y));
    // A lazy page scrolls its list, not a view.
    if (host.lazyPage != null) host.lazyPage.followScroll(y -> view.setTranslationY(-y));
    int request = host.generation;
    ArtworkLoader.load(
        host,
        host.server(),
        host.token(),
        art,
        1280,
        host.dp(WIDTH),
        host.dp(HEIGHT),
        () -> request == host.generation,
        picture -> {
          view.setImageBitmap(picture);
          view.animate().alpha(1f).setDuration(FADE_MS).start();
        });
  }
}
