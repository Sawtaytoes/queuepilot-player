package dev.queuepilot.bench.views;

import android.animation.ObjectAnimator;
import android.content.Context;
import android.graphics.Rect;
import android.view.KeyEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.ScrollView;
import dev.queuepilot.bench.shared.Look;

/** A ScrollView that moves so that the focused card always rests at the same place. */
final class PinnedColumn extends ScrollView {
  private final int place;
  private final Rect rect = new Rect();
  private final ObjectAnimator scroll = ObjectAnimator.ofInt(this, "scrollY", 0);

  PinnedColumn(Context context, int place) {
    super(context);
    this.place = place;
    setVerticalScrollBarEnabled(false);
    setFocusable(false);
    setSmoothScrollingEnabled(false);
    setClipChildren(true);
    scroll.setDuration(Look.SCROLL_MS).setInterpolator(new DecelerateInterpolator());
  }

  @Override
  public void requestChildFocus(View child, View focused) {
    super.requestChildFocus(child, focused);
    if (focused == null || !focused.isLaidOut()) return;
    focused.getDrawingRect(rect);
    offsetDescendantRectToMyCoords(focused, rect);
    int target = Math.max(0, rect.top - place);
    scroll.cancel();
    if (target == getScrollY()) return;
    scroll.setIntValues(getScrollY(), target);
    scroll.start();
  }

  /**
   * Arrow keys go to the window's focus search. The scroll view's own handling moves focus to a
   * card that is on the screen when the animation is still behind the focus.
   */
  @Override
  public boolean executeKeyEvent(KeyEvent event) {
    return false;
  }

  /** The animation above does all focus scrolling. */
  @Override
  protected int computeScrollDeltaToGetChildRectOnScreen(Rect child) {
    return 0;
  }
}
