package dev.queuepilot.player;

import android.content.Context;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Bounded disk cache under the app's cache directory for artwork and avatars. Entries are stored
 * as raw image bytes keyed by SHA-256 hex names and written atomically via temporary files.
 */
final class ImageDiskCache {
  private static final int TRIM_INTERVAL = 16;

  private final File dir;
  private final long maxBytes;
  private final AtomicInteger writes = new AtomicInteger();

  ImageDiskCache(File dir, long maxBytes) {
    this.dir = dir;
    this.maxBytes = maxBytes;
  }

  static ImageDiskCache forApp(Context context, String subdir, long maxBytes) {
    if (context == null) return null;
    File base = context.getApplicationContext().getCacheDir();
    if (base == null) return null;
    return new ImageDiskCache(new File(base, subdir), maxBytes);
  }

  /** Reads cached bytes if present, or null on miss. Touches mtime to maintain LRU order. */
  byte[] get(String key) {
    File file = entryFile(key);
    if (!file.isFile()) return null;
    try {
      byte[] bytes = Files.readAllBytes(file.toPath());
      if (bytes.length == 0) return null;
      file.setLastModified(System.currentTimeMillis());
      return bytes;
    } catch (Exception ignored) {
      return null;
    }
  }

  /** Returns the cached file's age in milliseconds, or -1 if absent. */
  long ageMs(String key) {
    File file = entryFile(key);
    if (!file.isFile()) return -1L;
    long mtime = file.lastModified();
    return mtime > 0 ? Math.max(0L, System.currentTimeMillis() - mtime) : -1L;
  }

  /** Atomically stores raw image bytes and periodically trims oldest entries past maxBytes. */
  void put(String key, byte[] bytes) {
    if (bytes == null || bytes.length == 0 || bytes.length > maxBytes) return;
    if (!dir.exists() && !dir.mkdirs() && !dir.isDirectory()) return;
    File target = entryFile(key);
    File tmp = new File(dir, target.getName() + "." + Thread.currentThread().getId() + ".tmp");
    try {
      try (FileOutputStream out = new FileOutputStream(tmp)) {
        out.write(bytes);
      }
      if (!tmp.renameTo(target)) {
        // Fallback overwrite on filesystems where renameTo fails over an existing file.
        if (target.delete()) {
          if (!tmp.renameTo(target)) tmp.delete();
        } else {
          tmp.delete();
        }
      }
      if (writes.incrementAndGet() % TRIM_INTERVAL == 0) trim();
    } catch (Exception ignored) {
      tmp.delete();
    }
  }

  private void trim() {
    long now = System.currentTimeMillis();
    File[] tmpFiles = dir.listFiles((d, name) -> name.endsWith(".tmp"));
    if (tmpFiles != null) {
      for (File f : tmpFiles) {
        if (now - f.lastModified() > 60_000L) f.delete();
      }
    }
    File[] files = dir.listFiles((d, name) -> name.endsWith(".img"));
    if (files == null || files.length == 0) return;
    long total = 0;
    for (File f : files) total += f.length();
    if (total <= maxBytes) return;
    Arrays.sort(files, Comparator.comparingLong(File::lastModified));
    long targetBytes = (maxBytes * 4L) / 5L;
    for (File f : files) {
      if (total <= targetBytes) break;
      long size = f.length();
      if (f.delete()) total -= size;
    }
  }

  private File entryFile(String key) {
    return new File(dir, sha256Hex(key) + ".img");
  }

  static String sha256Hex(String value) {
    try {
      byte[] hash =
          MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
      StringBuilder hex = new StringBuilder(hash.length * 2);
      for (byte b : hash) {
        hex.append(Character.forDigit((b >> 4) & 15, 16)).append(Character.forDigit(b & 15, 16));
      }
      return hex.toString();
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("Every Android device has SHA-256", e);
    }
  }
}
