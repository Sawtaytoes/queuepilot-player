package dev.queuepilot.player;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;
import org.junit.Test;

public final class ImageDiskCacheTest {
  @Test
  public void storesReadsAndTrimsOldestEntriesPastMaxBytes() throws Exception {
    File dir = Files.createTempDirectory("qp-disk-cache-test").toFile();
    try {
      ImageDiskCache cache = new ImageDiskCache(dir, 100);
      assertNull(cache.get("missing"));
      byte[] first = new byte[40];
      first[0] = 7;
      cache.put("first", first);
      // Backdate mtime to verify ageMs reports the real file age before get() touches it.
      File[] stored = dir.listFiles((d, name) -> name.endsWith(".img"));
      assertNotNull(stored);
      long twoHoursAgo = System.currentTimeMillis() - 7_200_000L;
      assertTrue(stored[0].setLastModified(twoHoursAgo));
      assertTrue("ageMs before get should reflect real age", cache.ageMs("first") >= 7_000_000L);
      assertArrayEquals(first, cache.get("first"));
      assertTrue("get should refresh mtime for LRU", cache.ageMs("first") < 60_000L);

      // Write 15 more entries (16 total = TRIM_INTERVAL) to trigger trim past maxBytes.
      for (int i = 0; i < 15; i++) {
        byte[] payload = new byte[20];
        payload[0] = (byte) (i + 1);
        cache.put("item-" + i, payload);
      }
      long total = 0;
      File[] files = dir.listFiles((d, name) -> name.endsWith(".img"));
      assertNotNull(files);
      for (File f : files) total += f.length();
      assertTrue("Disk cache should stay bounded near maxBytes, was " + total, total <= 100);
    } finally {
      File[] children = dir.listFiles();
      if (children != null) {
        for (File f : children) f.delete();
      }
      dir.delete();
    }
  }
}
