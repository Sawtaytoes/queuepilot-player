package dev.queuepilot.bench.shared;

import android.content.Context;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONObject;

/** The invented titles, read from the bundled JSON as the app reads a saved listing. */
public final class Catalog {
  public final String[] rail, rows, titles, subtitles, metas;

  public Catalog(Context context) {
    try (InputStream in = context.getAssets().open("catalog.json")) {
      byte[] bytes = new byte[in.available()];
      int at = 0, read;
      while (at < bytes.length && (read = in.read(bytes, at, bytes.length - at)) > 0) at += read;
      JSONObject json = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
      rail = strings(json.getJSONArray("rail"));
      rows = strings(json.getJSONArray("rows"));
      JSONArray all = json.getJSONArray("titles");
      titles = new String[all.length()];
      subtitles = new String[all.length()];
      metas = new String[all.length()];
      for (int i = 0; i < all.length(); i++) {
        JSONObject title = all.getJSONObject(i);
        titles[i] = title.getString("title");
        subtitles[i] = title.getString("subtitle");
        metas[i] = title.getString("meta");
      }
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  private static String[] strings(JSONArray array) throws Exception {
    String[] values = new String[array.length()];
    for (int i = 0; i < values.length; i++) values[i] = array.getString(i);
    return values;
  }
}
