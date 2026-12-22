package dev.queuepilot.bench.shared;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.util.LruCache;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * The app's ArtworkLoader without its network and disk parts: six background threads, a 32 MB
 * memory cache, and pictures decoded no larger than their view needs.
 */
public final class PosterLoader {
  public static final int CACHE_BYTES = 32 * 1024 * 1024;

  private PosterLoader() {}

  private static final Handler main = new Handler(Looper.getMainLooper());
  private static final ExecutorService images =
      Executors.newFixedThreadPool(
          6,
          work -> {
            Thread thread =
                new Thread(
                    () -> {
                      Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
                      work.run();
                    },
                    "artwork");
            thread.setDaemon(true);
            return thread;
          });
  private static final LruCache<String, Bitmap> cache =
      new LruCache<>(CACHE_BYTES) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
          return value.getAllocationByteCount();
        }
      };

  public static Bitmap remembered(String path) {
    return cache.get(path);
  }

  /** Call on the main thread; a remembered picture is delivered before this returns. */
  public static void load(
      Context context, String path, int width, int height, BooleanSupplier isWanted, Consumer<Bitmap> done) {
    Bitmap remembered = cache.get(path);
    if (remembered != null) {
      done.accept(remembered);
      return;
    }
    Context app = context.getApplicationContext();
    images.execute(
        () -> {
          if (!isWanted.getAsBoolean()) return;
          Bitmap image = cache.get(path);
          if (image == null) {
            image = decode(app, path, width, height);
            cache.put(path, image);
          }
          Bitmap ready = image;
          main.post(
              () -> {
                if (isWanted.getAsBoolean()) done.accept(ready);
              });
        });
  }

  private static Bitmap decode(Context context, String path, int width, int height) {
    try {
      BitmapFactory.Options options = new BitmapFactory.Options();
      options.inJustDecodeBounds = true;
      try (InputStream in = context.getAssets().open(path)) {
        BitmapFactory.decodeStream(in, null, options);
      }
      int size = 1;
      while (options.outWidth / (size * 2) >= width && options.outHeight / (size * 2) >= height) size *= 2;
      options.inJustDecodeBounds = false;
      options.inSampleSize = size;
      try (InputStream in = context.getAssets().open(path)) {
        return BitmapFactory.decodeStream(in, null, options);
      }
    } catch (Exception e) {
      throw new IllegalStateException(path, e);
    }
  }
}
