package dev.queuepilot.player;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import java.net.HttpURLConnection;
import java.net.URI;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * People's photos. Image redirects are credential-free and restricted to Plex's image hosts.
 * Photos download on their own four background threads and stay cached in memory and on disk so
 * Who's watching and Home show faces immediately across screens and app restarts.
 */
final class AvatarImage {
  static final int THREADS = 4;
  static final int MAX_MEMORY_BYTES = 8 * 1024 * 1024;
  static final long MAX_DISK_BYTES = 8L * 1024L * 1024L;
  static final long REFRESH_AFTER_MS = 60L * 60L * 1000L;

  /** Created on first use, so the pure methods below run in JVM unit tests. */
  private static final class Faces {
    static final Handler main = new Handler(Looper.getMainLooper());
    static final ExecutorService pool =
        Executors.newFixedThreadPool(
            THREADS,
            work -> {
              Thread thread =
                  new Thread(
                      () -> {
                        android.os.Process.setThreadPriority(
                            android.os.Process.THREAD_PRIORITY_BACKGROUND);
                        work.run();
                      },
                      "faces");
              thread.setDaemon(true);
              return thread;
            });
    static final LruCache<String, Bitmap> memory =
        new LruCache<>(MAX_MEMORY_BYTES) {
          @Override
          protected int sizeOf(String key, Bitmap value) {
            return value.getAllocationByteCount();
          }
        };
    static volatile ImageDiskCache disk;

    static ImageDiskCache diskCache(Context context) {
      ImageDiskCache existing = disk;
      if (existing != null) return existing;
      ImageDiskCache created = ImageDiskCache.forApp(context, "avatar-cache", MAX_DISK_BYTES);
      if (created != null) disk = created;
      return created;
    }
  }

  /** Runs a photo download on the photo threads. */
  static void background(Runnable work) {
    Faces.pool.execute(work);
  }

  /**
   * Loads a person's portrait from memory cache, disk cache, or the network. A memory-cached face
   * delivers immediately on the caller thread; disk hits deliver promptly and refresh in the
   * background if older than {@link #REFRESH_AFTER_MS}.
   */
  static void load(
      Context context,
      String address,
      BooleanSupplier isWanted,
      Consumer<Bitmap> done) {
    if (address == null || address.isEmpty()) return;
    Bitmap cached = Faces.memory.get(address);
    if (cached != null) {
      if (isWanted.getAsBoolean()) done.accept(cached);
      return;
    }
    Faces.pool.execute(
        () -> {
          if (!isWanted.getAsBoolean()) return;
          ImageDiskCache disk = Faces.diskCache(context);
          long diskAge = disk != null ? disk.ageMs(address) : -1L;
          byte[] stored = disk != null ? disk.get(address) : null;
          boolean deliveredDisk = false;
          if (stored != null) {
            Bitmap face = decodePortrait(stored);
            if (face != null) {
              Faces.memory.put(address, face);
              deliveredDisk = true;
              Faces.main.post(
                  () -> {
                    if (isWanted.getAsBoolean()) done.accept(face);
                  });
              if (diskAge >= 0 && diskAge < REFRESH_AFTER_MS) return;
            }
          }
          try {
            byte[] fresh = get(address);
            Bitmap face = decodePortrait(fresh);
            if (face != null) {
              if (disk != null) disk.put(address, fresh);
              Faces.memory.put(address, face);
              Faces.main.post(
                  () -> {
                    if (isWanted.getAsBoolean()) done.accept(face);
                  });
            } else if (!deliveredDisk) {
              Faces.main.post(
                  () -> {
                    if (isWanted.getAsBoolean()) done.accept(null);
                  });
            }
          } catch (Exception ignored) {
            if (!deliveredDisk) {
              Faces.main.post(
                  () -> {
                    if (isWanted.getAsBoolean()) done.accept(null);
                  });
            }
          }
        });
  }

  static Bitmap decodePortrait(byte[] bytes) {
    android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
    bounds.inJustDecodeBounds = true;
    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
    if (bounds.outWidth <= 0
        || bounds.outWidth > 4096
        || bounds.outHeight <= 0
        || bounds.outHeight > 6144) return null;
    android.graphics.BitmapFactory.Options options = new android.graphics.BitmapFactory.Options();
    options.inSampleSize = 1;
    while (bounds.outWidth / options.inSampleSize > 512) options.inSampleSize *= 2;
    return android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
  }
  static boolean redirectAllowed(String target) {
    try {
      URI u = URI.create(target);
      String host = u.getHost();
      return "https".equals(u.getScheme())
          && u.getUserInfo() == null
          && (u.getPort() == -1 || u.getPort() == 443)
          && host != null
          && (host.equals("plex.tv")
              || host.endsWith(".plex.tv")
              || host.equals("secure.gravatar.com")
              || host.equals("www.gravatar.com"));
    } catch (Exception e) {
      return false;
    }
  }

  static byte[] get(String address) throws Exception {
    String current = address;
    for (int attempt = 0; attempt < 4; attempt++) {
      URI imageUri = URI.create(current);
      if (imageUri.getHost() != null && imageUri.getHost().endsWith("gravatar.com")) {
        current = current.replaceAll("([?&])s=[0-9]+", "$1s=512");
        if (!current.matches(".*[?&]s=512(?:&.*)?"))
          current += (current.contains("?") ? "&" : "?") + "s=512";
      }
      HttpURLConnection c = (HttpURLConnection) URI.create(current).toURL().openConnection();
      c.setInstanceFollowRedirects(false);
      c.setConnectTimeout(8000);
      c.setReadTimeout(10000);
      try {
        int status = c.getResponseCode();
        if (status >= 300 && status < 400) {
          String next = URI.create(current).resolve(c.getHeaderField("Location")).toString();
          if (!redirectAllowed(next)) throw new IllegalStateException("Image redirect refused");
          current = next;
          continue;
        }
        if (status != 200 || c.getContentType() == null || !c.getContentType().startsWith("image/"))
          throw new IllegalStateException("Image is unavailable");
        try (var input = c.getInputStream();
            var output = new java.io.ByteArrayOutputStream()) {
          byte[] buffer = new byte[8192];
          int n;
          while ((n = input.read(buffer)) != -1) {
            if (output.size() + n > 4 * 1024 * 1024)
              throw new IllegalStateException("Image too large");
            output.write(buffer, 0, n);
          }
          return output.toByteArray();
        }
      } finally {
        c.disconnect();
      }
    }
    throw new IllegalStateException("Too many image redirects");
  }
}
