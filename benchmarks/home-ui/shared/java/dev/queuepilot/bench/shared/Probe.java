package dev.queuepilot.bench.shared;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.util.Log;
import android.view.FrameMetrics;
import android.view.KeyEvent;
import android.view.animation.AnimationUtils;
import java.io.File;
import java.io.FileWriter;
import java.util.Arrays;

/**
 * Records, in the same way in all three apps, when a key arrived, when focus moved, in which frame
 * the focus ring was first drawn, and each frame's FrameMetrics. Every event is a few numbers in
 * an array; nothing is written until the scene ends. Times are CLOCK_MONOTONIC.
 *
 * <p>The device script starts and ends a scene with two broadcasts, sent while nothing moves.
 */
public final class Probe {
  private static final String START = "dev.queuepilot.bench.START", STOP = "dev.queuepilot.bench.STOP";
  private static final int[] METRICS = {
    FrameMetrics.INTENDED_VSYNC_TIMESTAMP, FrameMetrics.VSYNC_TIMESTAMP, FrameMetrics.TOTAL_DURATION,
    FrameMetrics.UNKNOWN_DELAY_DURATION, FrameMetrics.INPUT_HANDLING_DURATION, FrameMetrics.ANIMATION_DURATION,
    FrameMetrics.LAYOUT_MEASURE_DURATION, FrameMetrics.DRAW_DURATION, FrameMetrics.SYNC_DURATION,
    FrameMetrics.COMMAND_ISSUE_DURATION, FrameMetrics.SWAP_BUFFERS_DURATION
  };

  private final Activity activity;
  private final HandlerThread thread = new HandlerThread("bench-probe");
  private final Handler handler;
  private final Log2 keys = new Log2(3), focuses = new Log2(3), rings = new Log2(4), frames = new Log2(METRICS.length);
  private final Stalls mainStalls = new Stalls();
  private Stalls otherStalls;
  private boolean isRecording;
  private volatile boolean isRecordingFrames;
  private int droppedReports;
  private String ringed = "";

  public Probe(Activity activity) {
    this.activity = activity;
    thread.start();
    handler = new Handler(thread.getLooper());
    activity
        .getWindow()
        .addOnFrameMetricsAvailableListener(
            (window, metrics, dropped) -> {
              if (!isRecordingFrames) return;
              droppedReports += dropped;
              long[] row = new long[METRICS.length];
              for (int i = 0; i < METRICS.length; i++) row[i] = metrics.getMetric(METRICS[i]);
              frames.add(row);
            },
            handler);
    IntentFilter filter = new IntentFilter(START);
    filter.addAction(STOP);
    BroadcastReceiver receiver =
        new BroadcastReceiver() {
          @Override
          public void onReceive(Context context, Intent intent) {
            if (START.equals(intent.getAction())) start(intent.getBooleanExtra("stalls", false));
            else stop(intent.getStringExtra("file"));
          }
        };
    if (Build.VERSION.SDK_INT >= 33) activity.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
    else activity.registerReceiver(receiver, filter);
    new FirstPosters(activity, handler).watch();
  }

  /** Call first in the activity's dispatchKeyEvent. */
  public void key(KeyEvent event) {
    if (!isRecording || event.getAction() != KeyEvent.ACTION_DOWN) return;
    keys.add(event.getEventTime() * 1_000_000, System.nanoTime(), event.getKeyCode());
  }

  /** Focus moved to this card or rail item, on the main thread. */
  public void focused(String id) {
    ringed = "";
    if (isRecording) focuses.add(System.nanoTime(), row(id), column(id));
  }

  /** Call from the pass that draws the ring around {@code id}; only its first frame counts. */
  public void ringDrawn(String id) {
    if (id.equals(ringed)) return;
    ringed = id;
    if (isRecording) rings.add(System.nanoTime(), AnimationUtils.currentAnimationTimeMillis(), row(id), column(id));
  }

  /** A second thread whose blocking matters, such as React Native's JavaScript thread. */
  public void watchStalls(Looper looper) {
    otherStalls = new Stalls();
    otherStalls.looper = looper;
  }

  private void start(boolean isWatchingStalls) {
    keys.clear();
    focuses.clear();
    rings.clear();
    handler.post(
        () -> {
          frames.clear();
          droppedReports = 0;
          isRecordingFrames = true;
        });
    mainStalls.looper = Looper.getMainLooper();
    mainStalls.set(isWatchingStalls);
    if (otherStalls != null) otherStalls.set(isWatchingStalls);
    isRecording = true;
  }

  private void stop(String file) {
    isRecording = false;
    mainStalls.set(false);
    if (otherStalls != null) otherStalls.set(false);
    handler.post(
        () -> {
          isRecordingFrames = false;
          try (FileWriter out = new FileWriter(new File(activity.getExternalFilesDir(null), file))) {
            out.write("{\"keys\":" + keys + ",\"focuses\":" + focuses + ",\"rings\":" + rings + ",\"frames\":" + frames);
            out.write(",\"droppedReports\":" + droppedReports + ",\"mainMessages\":" + mainStalls.durations);
            out.write(",\"jsMessages\":" + (otherStalls == null ? "[]" : otherStalls.durations) + "}");
          } catch (Exception e) {
            Log.e("BENCH", "cannot write " + file, e);
          }
          Log.i("BENCH", "written " + file);
        });
  }

  private static int row(String id) {
    return id.startsWith("card-") ? Integer.parseInt(id.substring(5, id.lastIndexOf('-'))) : -1;
  }

  private static int column(String id) {
    return Integer.parseInt(id.substring(id.lastIndexOf('-') + 1));
  }

  /** Rows of longs, kept flat so that recording one allocates only its arguments. */
  private static final class Log2 {
    private final int width;
    private long[] values = new long[8192];
    private int size;

    Log2(int width) {
      this.width = width;
    }

    void add(long... row) {
      if (size + width > values.length) values = Arrays.copyOf(values, values.length * 2);
      System.arraycopy(row, 0, values, size, width);
      size += width;
    }

    void clear() {
      size = 0;
    }

    @Override
    public String toString() {
      StringBuilder text = new StringBuilder("[");
      for (int i = 0; i < size; i++) {
        if (i % width == 0) text.append(i == 0 ? "[" : ",[");
        text.append(values[i]).append(i % width == width - 1 ? ']' : ',');
      }
      return text.append(']').toString();
    }
  }

  /** How long each message of one looper ran. Used only in runs that measure blocking. */
  private static final class Stalls {
    Looper looper;
    final Log2 durations = new Log2(2);
    private long began;

    void set(boolean isOn) {
      if (isOn) durations.clear();
      if (looper == null) return;
      looper.setMessageLogging(
          !isOn
              ? null
              : line -> {
                long now = System.nanoTime();
                if (line.charAt(0) == '>') began = now;
                else if (began != 0) durations.add(began, now - began);
              });
    }
  }
}
