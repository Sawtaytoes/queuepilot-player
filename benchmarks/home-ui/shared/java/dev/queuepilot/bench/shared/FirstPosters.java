package dev.queuepilot.bench.shared;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;
import android.view.PixelCopy;

/**
 * Reports when the first five posters are on the screen, from the window's own pixels, so that the
 * answer does not depend on how a framework loads a picture. It samples about every 30 ms and
 * stops at the first sample that shows all five.
 */
final class FirstPosters {
  private static final int COUNT = 5, CELL = 10, TALL = 12;
  private final Activity activity;
  private final Handler handler;
  private final Bitmap sample = Bitmap.createBitmap(COUNT * CELL, TALL, Bitmap.Config.ARGB_8888);
  private int tries;

  FirstPosters(Activity activity, Handler handler) {
    this.activity = activity;
    this.handler = handler;
  }

  void watch() {
    handler.postDelayed(this::look, 30);
  }

  private void look() {
    if (tries++ > 600) return;
    float dp = activity.getResources().getDisplayMetrics().density;
    int left = Math.round((Look.RAIL_WIDTH + Look.ROW_START + Look.RING_WIDTH) * dp);
    int top = Math.round((Look.HERO_HEIGHT + Look.ROW_LABEL + Look.ROW_TOP + Look.RING_WIDTH) * dp);
    int width = Math.round(COUNT * (Look.CARD_WIDTH + Look.CARD_GAP) * dp);
    Rect area = new Rect(left, top, left + width, top + Math.round(Look.POSTER_HEIGHT * dp));
    long wall = System.currentTimeMillis(), uptime = SystemClock.uptimeMillis();
    try {
      PixelCopy.request(
          activity.getWindow(),
          area,
          sample,
          result -> {
            if (result == PixelCopy.SUCCESS && isComplete()) report(wall, uptime);
            else watch();
          },
          handler);
    } catch (IllegalArgumentException notDrawnYet) {
      watch();
    }
  }

  private boolean isComplete() {
    for (int i = 0; i < COUNT; i++)
      for (int y = 3; y < TALL - 2; y += 3) {
        int color = sample.getPixel(i * CELL + 4, y);
        // The page and the placeholder are both darker than every part of the invented posters.
        if (Math.max(Color.red(color), Math.max(Color.green(color), Color.blue(color))) < 80) return false;
      }
    return true;
  }

  private void report(long wall, long uptime) {
    long asked = activity.getIntent().getLongExtra("t0", 0);
    Log.i("BENCH", "posters sinceStart=" + (asked == 0 ? -1 : wall - asked)
        + " sinceProcess=" + (uptime - Process.getStartUptimeMillis()));
  }
}
